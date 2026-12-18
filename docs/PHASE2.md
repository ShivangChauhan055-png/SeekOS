# SeekOS Phase 2 · Design aur interview notes

**30-second project pitch**

I built an offline Java search engine with a custom inverted index. SQLite persists file metadata and the first line of each word per file. Explicit refresh compares content hashes, changes only affected postings and commits one folder atomically. A new JVM can resolve AND queries using the stored postings without reopening the source files.

## 1. Ek example se samjho

P1 mein JVM band hone par HashMap chala jaata tha. P2 mein `index` command us mapping ko SQLite ki tables mein save karti hai. Agli baar `search` ek naya Java process hai. Usko original folder ke bina bhi last successful index milta hai.

Demo database ke selected rows ko join karke ye actual values milti hain.

| Normalized word | File | First line |
| --- | --- | ---: |
| binary | Algorithms.txt | 1 |
| binary | OS.txt | 2 |
| search | Algorithms.txt | 1 |
| getordefault | Frequency.java | 7 |
| deadlock | OS.txt | 1 |

`binary search` mein `binary` ki list mein do files hain. `search` ki list mein sirf Algorithms.txt hai. Chhoti list se start karo. Algorithms.txt doosri list mein bhi hai, isliye answer `Algorithms.txt:1`. OS.txt mein sirf binary hai, isliye reject. Agar ek file mein binary line 4 aur search line 9 par ho, result line 4 hoga. AND poori file par lagta hai. Exact phrase ya same-line match zaroori nahi hai.

## 2. Architecture aur execution flow

```mermaid
flowchart TD
    CLI["SeekOsCli"] -->|"One-shot"| S["FolderScanner"]
    CLI -->|"Persistent commands"| I["IndexStore"]
    I --> D["SqliteIndexStore"]
    D -->|"Check identity and version"| V["IndexSchema"]
    D -->|"index"| R["FolderRefresh"]
    R -->|"Complete walk and bounded reads"| S
    R -->|"New or changed bytes"| T["Tokenizer"]
    S -->|"One-shot text"| T
    R -->|"Transactional writes"| DB[("SQLite file")]
    D -->|"search terms"| T
    DB -->|"Requested postings via JDBC"| M["TextIndex"]
    T -->|"One-shot first lines"| M
    M -->|"Sorted hits"| O["CLI output"]
```

**Write path**

1. CLI arguments validate karta hai. Scanner root ko readable directory verify karke real absolute path leta hai. Missing folder par pehle hi error aa jaata hai.
2. DB parent create hota hai. JDBC connection par foreign keys enable hoti hain. Auto-commit off hota hai. Naye empty DB mein schema banta hai. Existing DB ki identity aur version check hote hain.
3. Root ka stable ID milta hai. Usi root ki saved file metadata `Map<relativePath, StoredFile>` mein aati hai. Complete folder listing chahiye, kyunki partial list ko deletion maan lena dangerous hai.
4. Har eligible path ko remaining map se remove karte hain. Capped read aur SHA-256 ke baad decide hota hai ki content change hua ya nahi. Ek hi byte array se digest aur UTF-8 lines nikalte hain. Pehle se decoded lines store nahi karte.
5. New ya changed file ke liye metadata upsert hota hai. File ID stable rehti hai. Us file ki purani postings replace hoti hain. Words ke IDs doosri files ke saath share hote hain.
6. Successful listing ke baad map mein jo paths bache hain woh deleted hain. Files delete karte hi foreign key cascade unki postings hata deta hai. Ab jin terms ki koi posting nahi bachi unko clean karte hain.
7. Sab sahi hua toh commit, uske baad CLI counts print karti hai. SQL ya traversal failure par rollback hota hai. Connection aur statements try-with-resources se close hote hain.

| Situation | Count | Database action |
| --- | --- | --- |
| Naya readable candidate | New | File aur first-line postings insert |
| Same path, different hash | Changed | Metadata update, old postings replace |
| Same bytes | Unchanged | Postings untouched, mtime badla ho toh sirf timestamp update |
| Oversized, decoding ya individual read failure | Skipped | Pehle ka valid record rakho, warna kuch insert mat karo |
| Successful scan mein path gayab | Deleted | Us root ki row delete, cascade postings |
| Missing root ya incomplete walk | Command fails | Last committed index ko preserve karo |

Ignored links, excluded folders, unsupported types aur DB sidecars ka skipped count nahi badhta. Regular file ko symlink se replace karne par woh eligible list se bahar ho jaati hai. Overlapping roots mein same physical file alag logical entries ho sakti hain.

**Read path**

1. Database file pehle check hoti hai. URI mein `mode=ro` ke saath open hoti hai. Missing DB par empty file create nahi hoti.
2. Ek read transaction ke andar distinct normalized terms nikaalte hain. Har word ke liye same prepared statement reuse hota hai. SQL sirf required rows deta hai. Koi term missing ho toh zero results.
3. Agar multiple roots hain toh virtual `folder-N` prefix lagta hai. Isliye do folders ke same filename ke words galti se combine nahi hote.
4. Java ka `TextIndex` query ke posting maps ko intersect karta hai. Earliest line choose karke results displayed path se sort karta hai. Search path mein scanner call nahi hai.

## 3. ER diagram aur schema

```mermaid
erDiagram
    folders ||--o{ files : contains
    files ||--o{ postings : has
    terms ||--o{ postings : appears_in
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
```

- **folders** · Root ka unique canonical path ek baar store hota hai. Ek folder empty bhi ho sakta hai.
- **files** · Composite unique key `(folder_id, relative_path)` same root mein duplicate rokti hai. Size bytes mein, modified time epoch milliseconds mein, SHA-256 32-byte BLOB mein. Hash identity key nahi hai. Same content wali do different files dono dikhti hain.
- **terms** · Normalized word ki single row. Unique B-tree index exact lookup mein help karta hai.
- **postings** · File aur term ka many-to-many relation. Composite primary key `(term_id, file_id)` duplicate pair rokta hai. `first_line` positive aur 1-based hai. Is value ka meaning dono keys ke combination se hi banta hai. `WITHOUT ROWID` composite key ko table ki storage key banata hai.
- **Indexes** · Unique constraints root, word aur folder plus relative path ke lookup cover karte hain. Posting primary key term se start hoti hai. Reverse direction mein file update/delete ke liye `postings_by_file(file_id)` alag index hai. Extra index se reads aur deletes mein help milti hai, saath mein writes aur storage cost badhti hai.
- **Integrity** · Har application connection par `PRAGMA foreign_keys=ON`. Folder delete hone se files, file ya term delete hone se related postings cascade hoti hain. Shared words ki cleanup tabhi hoti hai jab unka last reference chala jaaye.
- **Versioning** · `application_id = 0x53454B32`, `user_version = 1`. Ye pehla DB schema hai, isliye version 1 hai even though project P2 hai. Unknown version ya unrelated schema par command fail karti hai. Actual DDL [IndexSchema.java](../src/main/java/dev/seekos/storage/IndexSchema.java) mein hai. Future typed page/symbol locations ke liye explicit migration aur typed result model add kiya ja sakta hai. Abhi sirf text line stored hai.

Example lookup, jahan `?` ko JDBC se bind karte hain

```sql
SELECT f.folder_id, f.relative_path, p.first_line
FROM terms t
JOIN postings p ON p.term_id = t.id
JOIN files f ON f.id = p.file_id
WHERE t.word = ?;
```

## 4. Complete folder structure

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
│   ├── PHASE2.md
│   ├── PROGRESS.md
│   └── SETUP.md
├── examples/
│   ├── Algorithms.txt
│   ├── Frequency.java
│   └── OS.txt
├── mvnw
├── mvnw.cmd
├── pom.xml
└── src/
    ├── main/java/dev/seekos/
    │   ├── cli/
    │   │   └── SeekOsCli.java
    │   ├── search/
    │   │   ├── FolderScanner.java
    │   │   ├── TextIndex.java
    │   │   └── Tokenizer.java
    │   └── storage/
    │       ├── FolderRefresh.java
    │       ├── IndexSchema.java
    │       ├── IndexStore.java
    │       └── SqliteIndexStore.java
    └── test/java/dev/seekos/
        ├── cli/
        │   ├── SeekOsCliTest.java
        │   └── SeekOsJarIT.java
        ├── search/
        │   └── SearchTest.java
        └── storage/
            └── SqliteIndexStoreTest.java
```

## 5. Java classes aur unki zarurat

| Type | Kya karta hai aur kyun |
| --- | --- |
| Tokenizer · new | Locale.ROOT se lowercase, Unicode regex se tokens, LinkedHashSet se duplicate query words remove. HashMap.putIfAbsent har word ki pehli line rakhta hai. Dono modes same rules use karte hain. |
| IndexStore · new interface | CLI ko refresh aur search ka contract deta hai. JDBC details CLI mein leak nahi hoti. Nested Refresh record mein folder ID aur five counts hain. |
| SqliteIndexStore · new | DB path, prepared lookup, transaction boundary aur connection lifecycle own karta hai. Nested Operation functional interface read aur write ke liye same commit/rollback code reuse karata hai. |
| IndexSchema · new | Table DDL, constraints, application ID aur version ko ek jagah rakhta hai. Unrelated DB ko accidentally initialize karne se bachata hai. |
| FolderRefresh · new | Single root ka old-vs-current comparison, metadata upsert, posting changes aur deletions handle karta hai. Nested StoredFile record previous ID, digest aur time rakhta hai. |
| SqliteIndexStoreTest · new | Real temp SQLite files par constraints, rollback, restart, multiple roots aur edge cases verify karta hai. Fake DB se driver behavior test nahi hota. |
| SeekOsJarIT · new | Maven package ke baad ProcessBuilder se JVMs launch karta hai. Missing driver, missing native resources ya in-memory state par accidental dependence detect karta hai. |
| SeekOsCli · updated | Legacy aur persistent arguments route karta hai. Counts, hits aur exit code format karta hai. |
| FolderScanner · updated | Traversal filters aur capped file reads share karta hai. Listing record paths aur visit skips rakhta hai. Source record raw bytes aur timestamp saath rakhta hai taaki unchanged content ko decode na karna pade. Local Visitor NIO events handle karta hai. |
| TextIndex · updated | P1 ka term-to-file map aur smallest-list AND use karta hai. addPosting se DB ki selected rows isi algorithm mein aa sakti hain. Hit record path aur line return karta hai. |

**Maven** · Wrapper se build version repeatable rehta hai. Surefire unit/store tests chalata hai. Shade JDBC driver 3.51.1.0, service descriptor aur native binaries ko runnable JAR mein bundle karta hai. Failsafe packaged JAR ke integration tests chalata hai. Isliye final check `clean verify` hai. Sirf `test` karne se packaging verify nahi hoti.

## 6. DBMS, DSA, OS aur system design

- **DBMS** · Normalization se root path aur word repeat nahi hote. Foreign keys orphan postings rokti hain. Prepared statements data ko SQL syntax se separate rakhte hain. Atomicity ka example hai ki metadata update aur posting replacement saath commit hote hain. Constraints consistency enforce karte hain. Ek transaction ki reads same snapshot se aati hain. Commit ke baad agla process durable rows read kar sakta hai.
- **DSA** · Inverted index word se files tak pahunchta hai. HashMap membership average O(1) hai. Agar k distinct query terms hain, P total retrieved postings, s smallest list size aur h results hain, Java processing roughly O(P + s × k + h log h) hai, token lengths aur DB lookup cost alag hain. Memory roughly O(P + h) for nonempty posting lists. Missing term par early return hai. Common words memory usage badha sakte hain.
- **OS** · JVM ka heap process-local hai. Disk file process exit ke baad bhi rehti hai. NIO traversal, UTF-8 decoding, permissions, file handles, symlinks aur native driver loading OS se interact karte hain. Try-with-resources handles release karta hai. DB locks ki wajah se competing writers busy error de sakte hain.
- **System design** · Write path source files se derived data banata hai. Read path committed index dekhta hai. Refresh ke beech queries stale ho sakti hain. Har refresh mein N paths ki list aur previous metadata memory mein rehte hain. B eligible bytes hash karne ka cost O(B) hai. Sirf changed content tokenize hota hai. Cleanup changed/deleted refresh par vocabulary ko scan kar sakta hai. Long transaction simple rollback deti hai par writer contention badh sakta hai. Directory ka OS-level atomic snapshot nahi hai. Edit during scan ke baad refresh repeat karo.

**Rollback dry run** · Pehle `original` index karo. File ko `replacement value` karo. Test trigger posting insert par abort karta hai. Metadata aur old posting delete already ho chuke the, par commit pending tha. Rollback ke baad previous hash aur `original` match wapas milte hain. Trigger remove karke retry karne se new version commit hota hai.

## 7. Ten interview questions with short English answers

1. **Why use an inverted index?** It maps a term to matching files and positions, so queries can read selected posting lists without scanning source text.
2. **What does SQLite do here?** It stores the dictionary, file metadata and postings durably. Java owns tokenization, AND matching, first-line selection and ordering.
3. **Why use four tables?** Each folder, file and word has its own identity. A junction table models many-to-many membership and stores the first line for each pair.
4. **How do you prevent duplicates?** Unique paths and words constrain entity rows. A composite posting key prevents duplicate pairs. A per-file map keeps the first occurrence.
5. **Why hash every eligible file?** Size and timestamps can remain unchanged after edits. Hashing costs reads but avoids re-tokenizing identical content and detects same-size edits.
6. **How do you detect deletions safely?** Remove observed paths from a map of previous files for the selected root. Delete leftovers only after a complete traversal. Preserve skipped files.
7. **What happens if a write fails halfway?** The JDBC transaction rolls back metadata and postings together. A trigger-based integration test verifies the previous snapshot remains searchable.
8. **How does AND search work?** Start from the shortest posting map, check membership in every other map and return the minimum first line for qualifying files.
9. **Why add an index on file_id?** The posting primary key starts with term_id. A file-leading index helps locate all postings for one file during replacement or cascading deletion.
10. **How did you prove persistence?** A test indexes with one JVM, moves the source directory and searches with another JVM launched from the packaged JAR. The saved result still matches.

[Mac commands and reset](../README.md) · [Actual results, limits and commit message](PROGRESS.md)
