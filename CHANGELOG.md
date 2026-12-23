# Changelog

## 1.1.0

- Add one or more PDFs, Java files, text files or Markdown notes without indexing the rest of their folder.
- Search a single newly added file immediately. Return to all sources from the sidebar.
- Remember individual selections across restarts and update results when selected files change.
- Refresh or remove a source from the sidebar while keeping the original files on disk.

## 1.0.0

- Search Java source, UTF-8 notes and text PDFs across folders using local SQLite postings, Java syntax filters and live reconciliation.
- Preview matching lines and pages in the themed JavaFX desktop. Inspect relevance, cache activity and rolling latency.
- Build self-contained desktop images separately from the existing CLI. Added native installer recipes, platform checks, an isolated startup probe and SHA-256 manifests.
- Retained schema v2, profile locations, the Maven Wrapper and original push and pull request checks. No user database reset is required.
- Audited the original Linux and supplied Apple Silicon engine samples. Native release gates and signing status are in [validation](docs/VALIDATION.md).
