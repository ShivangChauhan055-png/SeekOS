# SeekOS progress

**Current** · P1, Java 21 command-line starter
**Next** · P2, persistent SQLite index
**Product** · Offline desktop search for Windows, macOS and Linux

| Phase | Deliverable | Status |
| --- | --- | --- |
| P1 | UTF-8 folder scan, in-memory AND query, first matching line, CLI | Implemented |
| P2 | SQLite storage, restart persistence and explicit refresh | Next |
| P3 | Background workers, file watcher, safe updates | Planned |
| P4 | Java AST filters, precise code lines and text PDF page search | Planned |
| P5 | JavaFX desktop search, preview, folder management and settings | Planned |
| P6 | Ranking, bounded cache, dashboard and benchmarks | Planned |
| P7 | Platform builds, installer tests and release documentation | Planned |
| Later | DOCX, OCR, global shortcut, optional local semantic search, separate download site | Backlog |

## P1 evidence

- Linux, Java 21 and Maven 3.9.11. Eight JUnit tests passed.
- Query binary search in examples returns Algorithms.txt at line 1.
- Query getOrDefault in examples returns Frequency.java at line 7.
- Java source is indexed as ordinary text. Comments can match. Each command rebuilds the in-memory index.
- Windows and macOS have CI jobs configured. No results on these platforms have been observed yet.

For every phase record the date, changed behavior, verification commands and outcomes, limitations and the next open task. Keep the README in sync with the working version.
