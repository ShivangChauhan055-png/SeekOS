# Search order, session cache and performance

[Run it](../README.md) · [Measurements](BENCHMARKS.md) · [Tests](VALIDATION.md) · [Integration](INTEGRATION.md)

Try **binary search** in the desktop demo. Open the File name order, then select Relevance again. The six matches remain available. The top result now opens BinarySearch.java on line 3. The title alone can never qualify a file.

![Local session measurements in dark mode](images/Performance-Dark.png)

## Read path

```mermaid
flowchart TD
  A["Controller and Latest"] --> B["Parse on search worker"]
  B --> C{"Result cache"}
  C -->|Hit| E["Immutable matches"]
  C -->|Miss or bypass| D["Read one SQLite snapshot"]
  D --> E
  E --> F["Scope and tab totals"]
  F --> G["Selected tab and order"]
  G --> H{"Current request and index?"}
  H -->|Yes| I["Results and preview"]
  H -->|Index changed| A
```

1. Controller snapshots the query and UI choices. Latest debounces typing, cancels superseded work and checks its request ticket before dispatch. SearchView validates input. SearchQuery preserves the ordered distinct words, type and case-sensitive Java identifiers.
2. WorkspaceIndex uses a local ResultCache. A miss opens a read transaction. IndexedSearch intersects the existing custom postings and AST filters. A text file may contain words on different lines. A PDF must contain all terms on one page. Each result retains the original anchor and any matched symbols. Folder IDs resolve in the same snapshot. Blank catalog requests bypass caching.
3. SearchView reapplies the current folder and Search, Starred or Recent membership on every lookup. It counts all scoped hits by category before selecting the tab. A PDF can contribute several matching pages. Relevance is automatic for keyword searches in Search. Default preserves engine order or Recent chronology. File name and File type are explicit options. With automatic relevance, blank and filter-only queries retain Default order.
4. The FX thread accepts the newest reply only. A different durable index revision schedules a retry. Results displays the already computed model. Existing preview jobs, access checks, theme switching, shortcuts and shutdown stay separate. A cache hit does not cache a rendered preview.
5. SeekOsCli shares Relevance only for indexed `search ... --sort relevance`. A typical CLI launch ends after one request. It gets no cross-process result cache. The original one-shot mode still works.

## How ranking works

Relevance strips the final extension of the basename. It applies Unicode NFC, splits CamelCase and acronym boundaries, lowercases with Locale.ROOT and treats whitespace, underscores and hyphens as separators. Comparison uses parsed keyword order. This rule does not change the tokenizer, split a code identifier into new index postings or change case-sensitive filter matching.

| Eligible hit for `binary search` | Points | Reason |
| --- | ---: | --- |
| BinarySearch.java or binary_search.md | 100 | Same ordered parts |
| MyBinarySearchNotes.md | 30 | All complete parts in the name |
| Search patterns.md | 5 | At least one complete part |
| Notes.txt or Research.txt | 0 | No whole part matches |

Use the strongest name rule once. Add 8 once if the returned symbols include a matching class, interface, record, enum, method or constructor declaration with the same normalized parts. The engine returns this evidence for structured matches. A plain keyword hit earns no invented declaration bonus. For example, `binary search method:binarySearch` can give an eligible BinarySearch.java 108 points. Requiring that method removes every file lacking it. No extra query or file read is performed by ranking. First-line postings cannot measure true frequency or phrase distance.

Sort by decreasing score, then the lexicographic virtual path (persisted folder-N prefix for multiple roots, normalized relative path, slash separators, NFC), raw spelling to disambiguate Unicode collisions, page and line ascending. Missing anchors use zero. This survives reopening the same index. A root removed and subsequently registered again can get a different ID.

## Cache and write consistency

ResultCache uses one access-order LinkedHashMap per workspace. The workspace namespace is implicit in its owner. The key contains a generation, ordered words, type and ordered exact filters. Cached values are immutable WorkspaceIndex.Hit lists with paths, anchors, symbols and bounded PDF snippets. No JavaFX objects, page images or document buffers are retained. Empty lists are valid negative results. The limits are **128 entries and 12,000 retained matches** across the map. An individual result over budget is returned uncached. Oldest accesses are evicted until both limits fit. Hit count bounds are a proxy for memory, with different actual byte sizes.

| Event | What happens |
| --- | --- |
| Create, replacement, deletion, rename or timestamp touch | FolderRefresh stages a delta. The writer validates and commits the batch, then notifies subscribers. A new empty root also matters. |
| Folder registration or removal | WorkspaceIndex checks connection-local changes in its fresh write transaction and publishes after commit. Removing a root leaves source files intact. |
| Refresh, watcher event, resume, reconciliation or repopulation | They share the write paths above. A scan with no delta keeps warm results. A rollback publishes nothing. |
| Clear cache, clear search history or turn off history | Drop retained results and advance the cache generation. History off also bypasses new entries. Clearing the cache alone leaves saved history intact. |
| Reset metrics | Forget counters, query samples and last batch. Cached matches, files, preferences and saved history remain. |

Readers subscribe by canonical database path before a cached lookup. The weak registry lets a replacement writer in the same JVM notify active readers. Cache locks cover short map operations. An expensive lookup or sort runs outside the lock, so concurrent misses may duplicate work. Example with a slow search in generation 7 and a committed rename in generation 8. Generation 7 can finish reading its consistent snapshot, but cannot populate generation 8. The separate index revision check protects FX delivery even for the same query. A different query also has a different Latest ticket. An intentional cache clear prevents repopulation without implying an index change.

Use **one active SeekOS writer per desktop profile**. This is process-local coordination. Close the desktop before any external database maintenance or CLI writes to that database, then reopen it. Replacing a database under a running application, hard-link aliases or cross-JVM cache notifications are outside this model. Schema v2 and the existing migration path are unchanged.

## Dashboard

![Performance in light mode](images/Performance-Light.png)

Open **Settings → Indexing → Performance**. Dashboard renders a Performance snapshot from Monitor, LatencyWindow and the cache. Monitor gets the file row count on a background thread and receives committed counts and durations from the writer. Folders are registered roots, including unavailable ones. Watcher state describes active monitoring. Indexing and refresh show indeterminate text when no reliable total is available. Last batch is a single committed root or watch batch, including a no-op. Time covers writer processing from root checks through staging, publication and cache notification in whole milliseconds, excluding the queue wait. Periodic reconciliation can replace a recent edit with an unchanged batch.

LatencyWindow stores the latest 128 accepted nonblank search times measured with System.nanoTime. Worker time includes validation, lookup, scoping, counting and sorting. It excludes debounce, executor wait, FX rendering and preview. Tab changes and refreshes can rerun the query. A canceled or rejected reply contributes no time sample. A lookup already started may still count, so sample and lookup totals can differ. For n sorted samples the one-based position is ceil(p × n). Empty fields show a dash. Hit rate divides hits by hits plus misses. Oversized loads count as misses. Explicit bypasses do not count. All metrics are local numeric values in memory. Existing optional history is separate.

## Costs and limits

A scan reads the entire corpus. Indexed work follows the requested posting lists and their intersection, plus output construction. LRU access averages constant map time for a fixed-size key. Evicting k entries costs O(k). Even a warm query still visits all H matches for scoping and counts. For M visible hits, scoring runs once per hit with work depending on name length and keyword comparisons, then sorting takes O(M log M) comparisons and O(M) extra records. No top-K truncation is used because every result remains accessible. Recording latency costs O(1). A snapshot sorts a copy of at most 128 numbers. Broad searches can spend more time ranking than reading the index. See the measured distribution before extrapolating.

P7 is reserved for platform packaging and native release validation. This deliverable ends with a JavaFX development launch and an executable CLI.
