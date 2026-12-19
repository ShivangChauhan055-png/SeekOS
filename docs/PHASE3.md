# Phase 3 · Concurrent indexing and filesystem monitoring

## Goal

SeekOS keeps one local SQLite index searchable while another JVM watches explicitly selected folders. Existing one-shot and explicit commands continue to work. Search still tokenizes in Java, loads the requested posting maps and intersects them in TextIndex. The same four-table schema and first matching line semantics apply.

[Build and flags](../README.md) · [Measured results and Mac demo](VALIDATION.md) · [Changes and Git integration](INTEGRATION.md) · [Original ER diagram](PHASE2.md)

## Runtime architecture

```mermaid
flowchart TD
    CLI["SeekOsCli"] -->|"watch"| Service["IndexingService"]
    Service -->|"Register trees"| Watch["DirectoryWatcher"]
    Watch -->|"File and directory hints"| Buffer["EventBuffer"]
    Buffer -->|"Quiet period or timer"| Service
    Service -->|"Versioned batch"| DBW["DatabaseWriter"]
    CLI -->|"index"| DBW
    DBW --> Refresh["FolderRefresh"]
    Refresh -->|"Full listing or changed paths"| Jobs["Bounded job queue"]
    Jobs --> Pool["FilePipeline workers"]
    Pool -->|"Read and hash"| Parser["FolderScanner and Tokenizer"]
    Parser -->|"Parsed results"| Results["Bounded result queue"]
    Results -->|"Writer drains"| Stage["Private SQLite TEMP tables"]
    Stage -->|"Validated commit"| DB[("SQLite WAL")]
    CLI -->|"search"| Store["SqliteIndexStore"]
    DB -->|"Committed snapshot"| Store
    CLI -->|"One shot"| RAM["In memory scan"]
    Store --> Text["TextIndex AND"]
    RAM --> Text
    Text --> Hits["Sorted file and line"]
```

A producer and consumer can share a thread. Here the dedicated writer takes the scanner's path list or an event batch and feeds the worker queue. It also drains the result queue. Only this thread prepares SQL for the batch. File workers never touch JDBC. The watch event thread stays responsive during parsing.

## Project tree

The listing is relative to the single SeekOS folder. Build products and runtime databases are omitted.

```text
SeekOS/
├── .gitattributes
├── .github/
│   └── workflows/
│       └── ci.yml
├── .gitignore
├── .mvn/
│   └── wrapper/
│       ├── LICENSE.txt
│       └── maven-wrapper.properties
├── README.md
├── docs/
│   ├── ASTRA_PROMPTS.md
│   ├── INTEGRATION.md
│   ├── PHASE2.md
│   ├── PHASE3.md
│   ├── PROGRESS.md
│   ├── SETUP.md
│   └── VALIDATION.md
├── examples/
│   ├── Algorithms.txt
│   ├── Frequency.java
│   └── OS.txt
├── mvnw
├── mvnw.cmd
├── pom.xml
├── src/
│   ├── main/
│   │   └── java/
│   │       └── dev/
│   │           └── seekos/
│   │               ├── cli/
│   │               │   └── SeekOsCli.java
│   │               ├── indexing/
│   │               │   ├── FilePipeline.java
│   │               │   ├── IndexingConfig.java
│   │               │   ├── IndexingStats.java
│   │               │   └── IndexingTask.java
│   │               ├── search/
│   │               │   ├── FolderScanner.java
│   │               │   ├── TextIndex.java
│   │               │   └── Tokenizer.java
│   │               ├── storage/
│   │               │   ├── DatabaseWriter.java
│   │               │   ├── FolderRefresh.java
│   │               │   ├── IndexSchema.java
│   │               │   ├── IndexStore.java
│   │               │   └── SqliteIndexStore.java
│   │               └── watch/
│   │                   ├── DirectoryWatcher.java
│   │                   ├── EventBuffer.java
│   │                   └── IndexingService.java
│   └── test/
│       └── java/
│           └── dev/
│               └── seekos/
│                   ├── cli/
│                   │   ├── SeekOsCliTest.java
│                   │   ├── SeekOsJarIT.java
│                   │   ├── WatchCommandTest.java
│                   │   └── WatchJarIT.java
│                   ├── indexing/
│                   │   └── FilePipelineTest.java
│                   ├── search/
│                   │   └── SearchTest.java
│                   ├── storage/
│                   │   ├── DatabaseWriterTest.java
│                   │   └── SqliteIndexStoreTest.java
│                   └── watch/
│                       ├── EventBufferTest.java
│                       └── IndexingServiceTest.java
└── tools/
    └── benchmark.py
```

## Classes and responsibilities

| New production type | What it does | Why it exists |
| --- | --- | --- |
| indexing/IndexingConfig | Validates threads, queue capacity, debounce and reconciliation interval | Reuse the same safe bounds in CLI and service calls |
| indexing/IndexingStats | Atomic counters, sampled queue depths and immutable Snapshot | Observe throughput and failures without logging paths or source text |
| indexing/IndexingTask | Root, file, operation, generation, prior digest, retry logic and a Result record | Workers decide from actual disk state, including delete followed by recreation |
| indexing/FilePipeline | ThreadPoolExecutor, per-pass job/result queues and sink callback | Bound memory for queued work and isolate cancelled batches |
| storage/DatabaseWriter | Serial executor, immutable Batch, cancellation, lifecycle | Keep a single writing owner per pipeline for explicit and watch modes |
| watch/EventBuffer | Synchronized per-root map, generation, quiet deadline and periodic deadline | Coalesce saves, invalidate stale work, limit event backlog and recover missed events |
| watch/DirectoryWatcher | Register directories and translate WatchService keys into change hints | Monitor recursively without doing SQL or tokenization in the event thread |
| watch/IndexingService | Start, register, reconcile, retry, stop, expose status | Keep monitoring logic independent of terminal output and any future interface |

**Updated classes** · SeekOsCli parses modes, validates options and supplies a status callback and a JVM shutdown hook. FolderScanner shares its exclusions, DB checks and safe path checks. FolderRefresh plans a full or partial refresh, stages results and publishes a transaction. SqliteIndexStore delegates explicit writes to DatabaseWriter and opens independent read-only connections for queries. IndexStore, IndexSchema, TextIndex and Tokenizer retain their existing contracts.

**Tests** · FilePipelineTest exercises workers and pressure. DatabaseWriterTest controls transaction interleavings. EventBufferTest covers coalescing, timer and overflow recovery. IndexingServiceTest drives actual file changes. WatchCommandTest checks input validation. WatchJarIT runs multiple JVMs. All four P1/P2 test classes are preserved.

## Thread lifecycle and execution flow

1. **Start.** The CLI installs a shutdown hook. The service starts a dedicated coordinator and returns immediately from start(). Its await() method blocks until termination and reports startup failure. Use a new service instance on restart. CLI execution waits on the service.
2. **Register.** The coordinator resolves roots, rejects missing, overlapping or excluded watch roots, creates the database parent and registers eligible subdirectories before the first indexing pass. The receiver then blocks in WatchService.take(). Events queued during registration are available after it starts.
3. **Produce.** Each root starts with a full scan pending. For regular file changes the receiver records CREATE, MODIFY or DELETE. A full pass uses REINDEX. Each root has its own counter. The synchronized monitor serializes changes to that counter, the pending map and deadlines. The coordinator waits with a timed wait until a quiet window or periodic deadline. No per-event timer threads are created.
4. **Plan.** One DatabaseWriter serializes batches. For a full refresh it requires a complete NIO listing and loads existing metadata for that root. For a partial refresh it reads metadata for just the selected paths. No folder-wide deletion inference is allowed for a partial batch.
5. **Parse.** A fixed number of platform worker threads consume an ArrayBlockingQueue. A task checks its path and parents, enforces the 2 MiB limit, reads bytes, compares attributes, hashes the bytes, and tokenizes only changed content. Identical content can still need an mtime update. Workers transfer lightweight metadata and first-line maps to a second ArrayBlockingQueue. Raw byte arrays are not queued for writing.
6. **Stage.** The writer records outcomes in connection-private TEMP tables. Its loop offers work until the input queue fills. Then it drains a result to free capacity. Blocking on both full queues would cause a circular wait. Timed polls detect worker termination. New pass queues cannot receive results from old workers. The executor reuses platform threads across passes.
7. **Publish.** After an intact scan the writer checks root identity, obtains a SQLite write lock, checks data_version and the current generation, applies set-based SQL, validates the generation again and commits. Committed counts are published only after success. See below for failure cases.
8. **Serve.** A separate JVM uses a read-only connection. All queried terms share one read snapshot. During a write it sees the previous complete snapshot, then a subsequent search can see the committed update. Searching never walks the source tree.
9. **Stop.** The Ctrl+C hook signals STOPPING and interrupts the coordinator. Waiting for a writer future is interruptible. A cancelled future interrupts the writer, which cancels worker loops. The receiver is interrupted out of take(), WatchService and JDBC resources are closed, and executors shut down. The receiver join and worker wait are each bounded at one second. The writer wait is bounded at two seconds. The external close waits up to five seconds. There are no scheduled futures to leak. Timer deadlines belong to the coordinator.

The service transitions from STARTING to INDEXING to WATCHING. More batches re-enter INDEXING. A failed initial registration or unrecoverable startup error leads to FAILED. Normal shutdown finishes at STOPPED. A timed-out close can return while still STOPPING if platform I/O has not returned. Daemon threads allow JVM exit. Never assume pending uncommitted work was flushed. A new startup reconciles it.

## One save, step by step

Suppose Graph.java originally contained PriorityQueue. An editor replaces it with HashMap. A delete and a create may arrive together. The buffer keeps the latest hint for the path. Even if that hint says DELETE, the worker checks the current file before removing a record. A readable replacement gets a new digest and term map. The transaction updates the file row and removes stale postings. Orphan terms are removed only when no files still use them. The next search finds Graph.java for HashMap. A match in some other file for PriorityQueue remains valid.

A rename is resolved as disappearance plus appearance. A new or moved directory triggers a registration walk and a full reconciliation, catching files created before registration. Invalid keys are removed. A directory change, OVERFLOW or too many distinct paths for the pending map also triggers full reconciliation. The periodic deadline covers providers that silently miss events. A failed root registration at startup is reported rather than claiming that monitoring is live.

## Concurrency and storage decisions

- The file queue capacity is Q. The result queue holds at most min(Q, W) maps, where W is the worker count. The event map holds at most Q paths per root before falling back to a full refresh. Worker submissions are bounded and the writer executor has a one-slot command queue. Synchronized submit permits one caller at a time.
- Terminology matters. File workers run concurrently. Separate CPU cores may execute them in parallel. The single writer serializes SQL. Reordering worker completions can change internal numeric IDs. Java still sorts the same displayed hits deterministically.
- Each batch captures a root generation. A later event invalidates the older batch. The coordinator requests a full pass after a stale attempt to recover both the discarded paths and the new hints. Events arriving after the final check remain queued. Eventual convergence requires the filesystem to settle. The DB and filesystem do not share an atomic snapshot.
- TEMP delta holds path, action, size, time and hash. TEMP tokens holds changed word locations. SQLite temp_store=FILE lets large staging data spill to local temporary storage. Temp data disappears with the connection. These tables are private, leaving persistent schema version 1 unchanged. Initial schema creation has its own short transaction. File processing happens outside the main publish transaction.
- The busy timeout is 2,500 ms per SQLite lock wait. WAL allows readers to keep a snapshot while the writer prepares changes. It adds sidecar files, checkpoint work and a requirement for suitable local filesystem locking. WAL is requested after checking the DB identity. Concurrent external writers still serialize via SQLite. A changed connection-local data_version after taking the write lock causes a rollback. The manual command reports a conflict and watch mode schedules recovery.
- SQL values are bound with prepared statements. A full refresh updates metadata, deletes only proven missing files, replaces changed postings, and removes unused vocabulary in one transaction. The final work still grows with change volume. A large all-files update may hold the writer lock longer. Splitting it across visible commits would weaken P2's all-or-nothing guarantee.

## Failures and recovery

| Failure | Response |
| --- | --- |
| Temporary read failure or unstable file | Up to three attempts with 40 and 80 ms waits. Retain the last good record on failure. Retry on later change or reconciliation. |
| Worker runtime failure | Isolate that path as skipped and count it. Fatal worker termination aborts the batch. |
| Ambiguous disappearance in a full listing | A failed read alone never proves a deletion. A later complete listing can remove it. |
| Incomplete traversal or invalid root | Abort without purging the old snapshot. Retry after 250 and 500 ms. Repeated failure during initial indexing exits. After successful startup, further recovery uses the configured reconciliation interval. |
| Watch overflow or unregistered subtree | Mark that root for re-registration and full reconciliation. Lost individual hints can be reconstructed from disk. |
| SQLite error or stale publish | Roll back. Keep the previous snapshot. A later scan reconstructs missing work. |
| Forced process termination | SQLite recovery protects committed transactions. In-memory events can disappear. Every startup does a full reconciliation. |

## Statistics and cost

The service method statistics() returns a thread-safe sample. Counters include completed and failed task attempts, active and peak worker counts, sampled job/result depths, observed events, ignored and combined events, queue pressure, superseded batches, total DB file count, last successful commit time and last pass duration/rate. Independent counters may be sampled at adjacent instants. A completed file task is distinct from a committed database change. Peak workers measures overlapping task execution, including I/O waits. CLI rate uses candidate paths divided by elapsed batch seconds, including skipped or unchanged paths. Counts and rates avoid printing private paths or contents.

Let N be candidate paths, D registered directories, B bytes examined, T changed token occurrences, U changed distinct file-word pairs, V stored vocabulary and H path depth. Full listing costs O(N + D) plus excluded entries encountered. Path validation adds O(N × H) filesystem checks. Hashing and tokenization cost O(B + T) with bounded file size and average constant-time hash operations. Partial batches select only affected paths. SQLite updates involve indexed lookups and set operations over U. Orphan cleanup can scan V after edits and deletes. A periodic registration and full scan can be expensive.

Memory includes O(D) registrations and O(N) listing plus metadata for a full root. Pending paths are bounded by Q per root. Up to W files are being parsed plus min(Q, W) queued results, each subject to the source limit, with extra heap for decoded strings and maps. Temporary storage grows with staged changes. This design bounds in-flight work rather than imposing a constant memory limit independent of folder size. Search continues to cost roughly O(P + k × s + h log h) in Java for P returned postings, k terms, shortest list s and h hits.

## Platform limits and future work

- Java WatchService timing depends on provider, filesystem and OS. Linux can hit native watch limits. Windows can invalidate handles during moves and process termination can skip hooks. macOS JDK providers may poll or merge quick edits. Any platform can delay, coalesce or lose events. Neither the debounce setting nor periodic interval is a guaranteed latency bound.
- Directories are registered recursively without following symlinks. Parent and file checks reduce path replacement risks but are not a security sandbox for adversarial filesystem races. Use trusted local roots. A file may still change just after a check. A long stream of changes can delay a stable commit.
- The service is process-local. Prefer one watcher for a database. No OS service installation, GUI, AST, PDF content search, AI, ranking or background daemon after CLI exit. Future work could reduce root-wide invalidation and optimize scanning of very large trees. Phase 4 remains separate.

[Actual test totals, benchmark and limitations](VALIDATION.md) · [Git integration and change list](INTEGRATION.md)
