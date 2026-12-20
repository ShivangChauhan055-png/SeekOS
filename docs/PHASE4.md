# Phase 4 · Java syntax and PDF pages

SeekOS answers two questions that raw file-level tokens cannot answer alone. Which files actually call a Java method, and which page of a PDF contains all of my terms? The demo separates mentions of `getOrDefault` from its declaration and invocation. Everything runs locally. The CLI never compiles indexed code or uploads documents.

[Commands](../README.md) · [Actual results](VALIDATION.md) · [Upgrade your checkout](INTEGRATION.md)

## Architecture

```mermaid
flowchart TD
    I["index or reconciliation"] --> S[FolderScanner]
    W["WatchService"] --> B[EventBuffer]
    B -->|overflow or invalid key| I
    B -->|coalesced paths| R[FolderRefresh]
    S --> R
    R --> Q[Bounded task queue]
    Q --> T["Workers / SHA-256"]
    T -->|Java| J["Tokenizer and JavaAnalyzer"]
    T -->|PDF| P[PdfAnalyzer]
    T -->|text| K[Tokenizer]
    T -->|unchanged| O[Bounded result queue]
    J --> O
    P --> O
    K --> O
    O --> D["Single writer / temporary tables"]
    D -->|atomic publish| DB[(SQLite)]
    C[SearchQuery] --> X[IndexedSearch]
    DB -->|read snapshot| X
    X --> A["TextIndex.commonKeys"]
    A --> H[SearchResult]
    H --> CLI[CLI output]
```

### Indexing and lifecycle

1. The original `index` command submits a full root. `watch` registers directories before its first scan. Debounced changes request a smaller batch. A missing event, overflow or restart can be repaired by a full scan. The database sits outside watched data in the demo.
2. The writer opens one connection, checks the application ID, handles schema changes, requests WAL and configures a 2.5 s busy timeout. Temporary tables are file-backed when SQLite spills them. The writer records `data_version` and reads previous digests and analysis states. A failed traversal never authorizes mass deletion.
3. The existing `FilePipeline` offers jobs while draining completed work. Queue capacity defaults to 64 paths. Results are capped at the smaller of worker count and queue capacity. Workers block when the writer falls behind. File reads, SHA-256, tokenization, AST traversal and PDF parsing happen on workers outside the main publication transaction. Workers never share a parser or JDBC connection.
4. Digest matches normally skip extraction. A timestamp-only update touches metadata. Changed content creates new posting data. Files are checked for changes during reads. Temporary read errors get up to three attempts with 40 and 80 ms waits. A missing source during a full scan can be retried on the next pass.
5. The writer stages results in private `delta`, `tokens`, `symbols`, `pages` and `page_words` tables. After checking the root, generation and competing commits, it updates the folder in a transaction. Replacements drop old children, insert new rows and prune vocabulary used by neither posting table. Each registered root commits separately. A failed statement rolls back its batch.
6. A second JVM can read a committed snapshot during indexing. On Ctrl+C, P3 cancellation and bounded waits still apply. Outstanding work may need startup reconciliation. The watcher exists only while running. Events vary by OS and a source may change immediately after it is checked.

## Components

| Class | Responsibility and reason |
| --- | --- |
| `extract.DocumentData` | Transfers analysis state, distinct `Symbol(category, name, line)` and `Page(number, text, words)` data without retaining live parser objects. |
| `extract.JavaAnalyzer` | Creates a Java 21 parser per changed source. Collects identifiers and locations only from a successful syntax tree. |
| `extract.PdfAnalyzer` | Uses PDFBox 3 with file-backed input, a bounded stream cache, one traversal, blank-page padding and bounded text collection. |
| `extract.PdfLimits` | Validates JVM properties for explicit and watched indexing. Its configuration is stored with PDFs to invalidate stale results when limits change. |
| `search.SearchQuery` | Parses a search into distinct text words, an optional type and exact `Filter` records. Rejects incompatible requests before database access. |
| `search.SearchResult` | Carries the displayed relative path, file name accessor, type, optional line/page, matched symbols and preview. A later client can consume it without parsing CLI output. |
| `storage.DocumentStage` | Isolates SQL for new temporary tables and publication. Only the database writer invokes this code. |
| `storage.IndexedSearch` | Loads matching posting lists and evidence with bound parameters. Intersects file or page identities through the original Java index algorithm, then loads only matching previews. |

Existing `IndexingTask` decides which extractor runs. `FolderScanner` accepts PDFs for persistent operations. `IndexingStats` and `IndexingService` expose diagnostics. `IndexSchema` owns DDL. `FolderRefresh` owns staging and commit. `IndexStore.searchDetailed` exposes structured data. The legacy `search` projection uses line 0 when there is no applicable source line. `SeekOsCli` formats hits. `Tokenizer` owns word and preview rules.

## Java extraction

JavaParser Core 3.28.2 supplies a grammar and an abstract syntax tree (AST). A declaration, an invocation and a string containing the same letters have different node kinds. The visitor records simple names at their identifier positions. Imports use the start of the declaration. Lines start at 1. Distinct lines are stored. Repetitions of one category and name on the same line collapse into a single entry.

| Operator | Syntax | Example |
| --- | --- | --- |
| `class`, `interface`, `enum`, `record` | Corresponding declaration | `class:Student` |
| `constructor` | Ordinary or compact constructor | `constructor:Student` |
| `method` | Method declaration | `method:binarySearch` |
| `calls` | MethodCallExpr | `calls:getOrDefault` |
| `new` | ObjectCreationExpr | `new:HashMap` |
| `uses` | ClassOrInterfaceType, including generic arguments and object creation types | `uses:PriorityQueue` |
| `variable` | VariableDeclarator, including fields and locals | `variable:scores` |
| `imports` | Written import name, including a literal wildcard where present | `imports:java.util.HashMap` |

An import alone, a comment and a string do not constitute a type use. For `java.util.Map` the stored name is `Map`. A static access written as an expression may lack a type node. Method references are separate from invocations. The index does not bind overloads, infer receivers, resolve wildcard imports, follow aliases or require compilation. An unresolved name can still be syntactically valid. Invalid or incomplete trees produce `JAVA_TEXT_ONLY` and replace previous structured matches with plain text when decoding succeeds.

## PDF extraction and limits

Apache PDFBox 3.0.8 reads PDF objects, text operators, fonts and character mappings. A worker hashes a file in 64 KiB blocks. It seeks back to the start for extraction on a miss. A stripper visits pages once, preserves one-based physical numbering, compacts whitespace and saves a body plus distinct page words. There is no rendering or OCR. Displayed page labels printed by a book can differ from the physical number.

```sh
java -Dseekos.pdf.maxMiB=16 -Dseekos.pdf.maxPages=150 -Dseekos.pdf.maxChars=500000 -Dseekos.pdf.pageChars=32000 -Dseekos.pdf.cacheMiB=2 -jar target/seekos.jar index demo --db .local-data/limited.sqlite
```

| Property after `seekos.pdf.` | Default | Allowed | Purpose |
| --- | ---: | ---: | --- |
| `maxMiB` | 32 | 1–256 | Input file size |
| `maxPages` | 300 | 1–5000 | Physical pages |
| `maxChars` | 1000000 | 1–10000000 | Total extracted UTF-16 units |
| `pageChars` | 64000 | 1–500000 | Per-page text and text-position budget |
| `cacheMiB` | 4 | 1–128 | In-memory PDFBox scratch stream budget |

Use the same JVM properties before `-jar` in watch mode. The mixed scratch cache allows a further 128 MiB of backing storage. At most 100,000 distinct page-word pairs are accepted per PDF. These caps bound selected stages. They cannot cap every allocation, decompression or time spent inside PDFBox or JavaParser. Keep trusted local inputs, a writable temp directory and a conservative worker count. Extracted private content may appear in SQLite, scratch storage or output.

- Valid empty and image-only documents can be listed by type with `NO_TEXT`. There are no invented keywords. Layout, encoding, hyphenation, unusual fonts or missing Unicode maps can affect results.
- `ENCRYPTED`, `INVALID_PDF` and `LIMIT` reject the entire candidate and drop any previously searchable copy to avoid stale previews. A rejected new file appears in diagnostics, outside the legacy skipped count. A malformed PDF gets bounded retries. PDFBox may recover some damaged inputs. Extraction I/O errors inside the parser can also be treated as invalid.
- A transient filesystem read failure produces `SKIPPED` and keeps the previous snapshot. A later successful pass repairs the file. This is best effort for editors that save in stages. An unchanged `NO_TEXT` or `JAVA_TEXT_ONLY` row is not parsed repeatedly. Rejected PDFs can be retried on later scans.

## Relational design

```mermaid
erDiagram
    folders ||--o{ files : contains
    files ||--o{ postings : has
    terms ||--o{ postings : identifies
    files ||--o{ java_symbols : declares
    files ||--o{ pdf_pages : contains
    pdf_pages ||--o{ page_postings : has
    terms ||--o{ page_postings : identifies
    folders {
        INTEGER id PK
        TEXT path UK
    }
    files {
        INTEGER id PK
        INTEGER folder_id FK
        TEXT relative_path
        INTEGER size_bytes
        INTEGER modified_ms
        BLOB sha256
        TEXT file_type
        TEXT analysis_state
        TEXT pdf_profile
    }
    terms {
        INTEGER id PK
        TEXT word UK
    }
    postings {
        INTEGER term_id PK,FK
        INTEGER file_id PK,FK
        INTEGER first_line
    }
    java_symbols {
        INTEGER file_id PK,FK
        TEXT category PK
        TEXT name PK
        INTEGER line PK
    }
    pdf_pages {
        INTEGER id PK
        INTEGER file_id FK
        INTEGER page_no
        TEXT body
    }
    page_postings {
        INTEGER term_id PK,FK
        INTEGER page_id PK,FK
    }
```

Folder paths and dictionary words are individually unique. Files are unique within a folder by relative path. Pages are unique by file and page number. Composite primary keys prevent duplicate file and page postings. Cascading foreign keys delete children and the writer prunes unreferenced words. The body appears once per page. Each term references that page through its ID. SQLite B-trees support exact lookups. `symbols_lookup(category,name,file_id,line)` serves structure queries. `files_by_type`, `postings_by_file` and `postings_by_page` support filtering and cleanup.

### Migrating a Phase 3 database

Stop older writers, close other connections and take a consistent backup before upgrading. Keep any sidecars with their corresponding DB. Ordinary search can read v1 without changing it. Filtered searches against v1 request an upgrade. Run the new JAR on each previously indexed root using its original path and the same database.

```sh
java -jar target/seekos.jar index examples --db .local-data/demo.sqlite
java -jar target/seekos.jar search "uses:HashMap" --db .local-data/demo.sqlite
```

The writer checks application ID `0x53454B32`. New databases and accepted v1 databases share the v2 upgrade. ALTER, backfill, new tables, indexes and `user_version=2` commit as a single schema transaction. A failed migration rolls back. A subsequent failed scan can leave the schema upgraded with pending work. A different application or unknown version is rejected. Older binaries require a separate v1 backup.

Old Java rows become `PENDING`. A pending digest is treated as an existing file requiring fresh analysis. Its ID survives. Refresh each root even if its files have identical content. Until then another root can still have only text hits. To check progress use a read-only SQLite viewer and `SELECT folder_id, count(*) FROM files WHERE analysis_state='PENDING' GROUP BY folder_id`. A changed PDF limit profile also forces fresh analysis.

## Query execution

1. Whitespace separates operands. A colon is reserved for filters. Text is tokenized into distinct Unicode letter, mark, number and underscore sequences with locale-independent lowercase. Shell quotes pass a single argument. Operators and type values ignore case. Java names and full import strings use exact case.
2. Unknown operators, empty values, unsupported types, conflicting types and Java filters combined with non-Java types are usage errors. Duplicate operands collapse. No OR, phrase, substring, fuzzy or ranking operators are implemented.
3. A read-only transaction retrieves each required posting list using prepared statements. SQL joins only matching terms to their files or pages. A type alone lists files once. Java symbols use the earliest line per filter per file. A type restricts keyword lookups. Filters must all hold in the same file, possibly on different lines or in different methods.
4. `TextIndex.commonKeys` starts with the smallest map. Each key must be present in all maps. PDF keys include page identity. `deadlock` maps to pages 1 and 4 and `binary` to page 2 in the demo, so `deadlock binary type:pdf` is empty.
5. Return one result per source file or matching PDF page. Ordinary text uses the earliest matching line across terms. Structured results prioritize the earliest matched symbol and keep each filter's evidence. Type-only hits have no line or page. Previews start up to 44 characters before the first matching token with about 160 characters of context and optional ellipses. Ordering is by displayed relative path and then numeric page. Multiple roots receive a virtual folder prefix.

### Complexity and trade-offs

Let B be bytes examined, A parsed AST nodes, E extracted text units, P the total length of retrieved lists, k the operand count, m the shortest list, and H the number of hits.

- A full reconciliation enumerates the tree and hashes eligible files in O(B) byte work plus directory entries. Changed documents add parser-dependent work, an O(A) AST walk and word scanning proportional to text length in ordinary inputs. PDF stream processing and grammar parsing have input-dependent costs. SQL writes include B-tree maintenance. Orphan cleanup may scan the vocabulary on changes.
- After indexed SQL lookups, Java builds maps in expected O(P). Membership tests cost expected O(k × m). Sorting costs O(H log H). Fetching and scanning matching PDF bodies adds one lookup per returned page and work proportional to text inspected. There is no per-query source scan.
- Search memory is O(P + H) plus previews and temporary page text. Full indexing holds the file list and prior metadata, bounded tasks, per-worker parser data and bounded completed outputs. Disk grows with file metadata, dictionary, postings, symbol locations and extracted pages. A broad query can still load large lists.
- Separating page and file postings keeps the original line contract. Persisting text supports offline previews after a move and increases storage and privacy cost. Future options include batched preview reads, per-root migration progress and optional symbol resolution. GUI, OCR and semantic search are outside this phase.

## Release tree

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
├── demo/
│   ├── CS-Notes.pdf
│   ├── Checklist.txt
│   ├── NotesOnly.java
│   ├── Revision.md
│   └── Student.java
├── docs/
│   ├── ASTRA_PROMPTS.md
│   ├── INTEGRATION.md
│   ├── PHASE2.md
│   ├── PHASE3.md
│   ├── PHASE4.md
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
│   │               ├── extract/
│   │               │   ├── DocumentData.java
│   │               │   ├── JavaAnalyzer.java
│   │               │   ├── PdfAnalyzer.java
│   │               │   └── PdfLimits.java
│   │               ├── indexing/
│   │               │   ├── FilePipeline.java
│   │               │   ├── IndexingConfig.java
│   │               │   ├── IndexingStats.java
│   │               │   └── IndexingTask.java
│   │               ├── search/
│   │               │   ├── FolderScanner.java
│   │               │   ├── SearchQuery.java
│   │               │   ├── SearchResult.java
│   │               │   ├── TextIndex.java
│   │               │   └── Tokenizer.java
│   │               ├── storage/
│   │               │   ├── DatabaseWriter.java
│   │               │   ├── DocumentStage.java
│   │               │   ├── FolderRefresh.java
│   │               │   ├── IndexSchema.java
│   │               │   ├── IndexStore.java
│   │               │   ├── IndexedSearch.java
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
│                   │   ├── Phase4JarIT.java
│                   │   ├── SeekOsCliTest.java
│                   │   ├── SeekOsJarIT.java
│                   │   ├── WatchCommandTest.java
│                   │   └── WatchJarIT.java
│                   ├── extract/
│                   │   └── JavaAnalyzerTest.java
│                   ├── indexing/
│                   │   └── FilePipelineTest.java
│                   ├── search/
│                   │   ├── SearchQueryTest.java
│                   │   └── SearchTest.java
│                   ├── storage/
│                   │   ├── CodeSearchTest.java
│                   │   ├── DatabaseWriterTest.java
│                   │   ├── PdfSearchTest.java
│                   │   └── SqliteIndexStoreTest.java
│                   └── watch/
│                       ├── EventBufferTest.java
│                       └── IndexingServiceTest.java
└── tools/
    └── benchmark.py
```
