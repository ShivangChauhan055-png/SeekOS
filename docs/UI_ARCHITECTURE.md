# Desktop architecture

SeekOS uses a small MVC design. JavaFX owns presentation and interaction. The existing Java library owns query semantics and publication. The command-line entry point and GUI are peers. Running the GUI requires no subprocess calls to the CLI.

```mermaid
flowchart TD
  A["SeekApplication"] --> B["Controller"]
  B --> V["Sidebar, Results, Reader, Dialogs"]
  V -->|events| B
  B --> Q["Latest query and SearchView"]
  Q --> W["WorkspaceIndex and IndexedSearch"]
  B --> M["Monitor"]
  M --> I["IndexingService"]
  I --> P["WatchService and bounded workers"]
  P --> D["DatabaseWriter"]
  D --> S[("SQLite v2")]
  W --> S
  I -->|commit| B
  V --> L["PreviewLoader and FileAccess"]
  L --> F["Authorized local files"]
  B --> T["LocalState snapshots"]
```

## Lifecycle and ownership

1. `SeekApplication.init` opens the application directory, attempts an exclusive desktop lock and reads preferences before the FX scene exists. `start` loads local assets, clamps geometry to an available monitor, installs the scene and starts the controller. The native decorated Stage handles OS window controls.
2. The scene root is a StackPane for the main BorderPane, notifications and the modal overlay. The left VBox has fixed branding and footer with scrolling navigation. The center BorderPane has the search header above a horizontal SplitPane. The bottom HBox spans the window. The reader can replace the split. On narrow windows the same controls are reachable through a navigation dialog.
3. The FX thread owns the scene graph, selection, query text, scope and mutable preferences. Background operations receive detached values. `Platform.runLater` applies results, settings errors or monitor updates. Theme and visibility use JavaFX style classes, listeners and bindings.
4. `stop` invalidates outstanding revisions, stops timers and shuts down execution lanes. A non-daemon shutdown thread waits for control operations and preference writes, stops the monitor, writes the final snapshot and releases the lock. Writer and watcher shutdown have bounded waits. Native or blocked IO may take longer to unwind. Resume or restart reconciles missed edits.

## Search and preview

```mermaid
sequenceDiagram
  participant U as FX controls
  participant Q as Query executor
  participant D as SQLite
  participant R as Reader executor
  U->>Q: Capture text, scope, revision and selected tab
  Q->>Q: Debounce 180 ms and validate
  Q->>D: Read roots and matches in one transaction
  D-->>Q: Matching paths, symbols, lines or pages
  Q->>Q: Scope, count, tab and sort
  Q-->>U: Deliver current revision only
  U->>R: Select hit and assign preview revision
  R->>R: Authorize path, read and style or render
  R-->>U: Apply if the selection still owns the revision
```

A new query cancels scheduled work. Cancellation is cooperative, so `Latest` checks the revision before dispatch and inside the queued delivery. The preview has its own revision. A pending search invalidates preview work and disables the old reader. Reusable result cells carry a separate update counter. Two snippet workers share a 64-job queue. Recycled cells cancel previous jobs and discard late replies.

`WorkspaceIndex.search` reuses `SearchQuery` and `IndexedSearch`. With a blank field it merges four type-only result sets. For several roots it resolves the engine's `folder-N` prefix against IDs read in the same snapshot. A hit carries the true root and validated relative path. Two files with the same name remain distinct. Page number participates in selection restoration. Ordinary words use the existing case-insensitive AND semantics. Java filters match exact syntactic names in one file. PDF terms intersect on one page. Default order is unchanged. Folder and saved-list scope are applied before tab counts. Name and type sorts are optional. Materializing the hit list costs memory proportional to hits even though cells are virtualized.

## Monitoring and transactions

- One scheduled control executor serializes registration, removal, pause, resume, manual refresh and two-second root availability checks. A missing drive can retain committed results. Changes in reachable roots trigger a reconnect.
- `Monitor` stops the old service before membership writes. `WorkspaceIndex.register` checks overlapping paths and inserts a selection transactionally. `remove` deletes the selected folder, cascades dependent rows and prunes terms unused by both source and PDF postings. Errors roll back. Original files remain untouched.
- A live refresh requests reconciliation through the existing EventBuffer. While paused an explicit refresh uses a scoped DatabaseWriter. Resume opens one service over all available roots. Existing bounded queues, parsing workers, debounce and generation checks protect the single writer. The added typed `IndexingService.Commit` contains the published delta, initial flag, state and total. A change schedules a query with the user's existing selection. Superseded monitor generations cannot publish later events.
- No schema bump. Schema 2 keeps `folders`, `files`, `terms`, `postings`, `java_symbols`, `pdf_pages` and `page_postings`. See [ER diagram and constraints](PHASE4.md). Connections enforce foreign keys and use a busy timeout. Reads use read-only SQLite URIs. User values are bound as parameters.
- `LocalState` stores UI-only preferences separately in a temporary properties file then replaces the old file atomically where supported. The fallback replaces it normally. Identity checks use indexed rows and prepared statements. Removing a root forgets saved references. Query history has its own clear action. Store backups of both settings and DB for a complete recovery. Cross-file updates are reconciled on startup, with no cross-file atomicity guarantee.

## Class map

All new presentation classes live in `src/main/java/dev/seekos/desktop`. The storage adapter is in `storage`. The shared service extension is in `watch`.

| Class | Responsibility and entry points |
| --- | --- |
| SeekApplication | JavaFX lifecycle, native Stage, local profile, lock and window bounds |
| Controller | Binds events, snapshots UI state and coordinates `search`, `status`, `expand` and shutdown |
| Ui | Bundled font loading, vector paths, accessible buttons, CSS and transitions |
| Sidebar | Folder and saved views, recent queries and folder context menu |
| Dialogs | Modal focus and navigation, folder confirmation, settings, syntax, sort and filters |
| Results | Search field, category counts, virtual ResultCell, snippets and keyboard selection |
| SearchView | Validates input, derives filtered results, tab counts and selection by path and page |
| Reader | Read-only document, controls, source navigation, PDF zoom and selection copying |
| Highlight | Produces bounded lexical style spans and uses actual result locations for symbol highlights |
| PreviewLoader | Worker-side text extraction, excerpts and PDF page rasterization |
| FileAccess | Validates membership and file identity, uses Desktop to open or reveal |
| Latest | One scheduled worker per lane, cancellation and revision checks |
| LocalState | Preferences, recent files, starred paths and history load and save |
| Monitor | Bridges live indexing, paused manual refresh and folder membership |
| Demo | Copies original local fixtures into a new user-owned directory after opt-in |
| WorkspaceIndex | SQLite transactions, Hit identity, lookup, registration, prune and removal |
| IndexingService (extended) | Publishes typed commits and accepts explicit refreshes on the existing queue |

## Reader boundaries

The scanner checks regular files and strict UTF-8 under 2 MiB. Preview text is joined with LF. A style window contains up to 80,000 UTF-16 units. Line jumps, earlier and later sections provide access to longer inputs. The Java lexer supplies display colors. Structured matching remains JavaParser's job. Markdown headings and code fences are styled as source with no external loading.

PDFBox reopens one document per request. It checks byte and page limits, permissions, selected page bounds and text limits. A mixed scratch cache, image subsampling, 5,200-pixel side and six-million-pixel output cap constrain rendering. After rendering, file key, size and modification time are compared. Resources close even when a request fails. The FX thread uploads the resulting pixel buffer to a WritableImage. A simple unrotated horizontal text run can supply highlight rectangles. If no safe marks are available on a matched page, the reader displays its indexed excerpt instead. Ligatures, unusual transforms, scanned content and changed files can limit coverage.

## Dependency choices

- OpenJFX Controls 21.0.8 brings base and graphics, including platform-specific code. JavaFX layout, observable state and CSS suit this existing Java project. Swing would require a different styling model. Electron would add a separate web runtime.
- RichTextFX 0.11.5 supports selectable styled text, paragraph graphics and virtualized scrolling. A TextArea has limited per-token styling. A custom TextFlow reader would require implementing selection and scrolling. Flowless virtualizes paragraphs, ReactFX provides event streams, UndoFX supplies text change history infrastructure and WellBehavedFX supports key and mouse mappings. The reader remains read-only.
- The OpenJFX Maven plugin 0.0.8 launches the correct JavaFX runtime. Manual module paths and platform-specific SDK folders are unnecessary. Maven Shade excludes the UI classes, resources and graphical dependencies. CI uses the same three OS jobs. Surefire checks desktop classes and assets without a display. Failsafe tests the packaged CLI.
