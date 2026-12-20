package dev.seekos.storage;

import dev.seekos.search.TextIndex;
import dev.seekos.search.SearchResult;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** One explicit refresh affects one root. A query sees all committed roots. */
public interface IndexStore {
    record Refresh(long folderId, int added, int changed, int skipped, int unchanged, int deleted) {}

    Refresh refresh(Path directory) throws IOException;
    List<SearchResult> searchDetailed(String query) throws IOException;

    /** Legacy line-only projection. Zero means no source line is applicable. */
    default List<TextIndex.Hit> search(String query) throws IOException {
        return searchDetailed(query).stream()
                .map(hit -> new TextIndex.Hit(hit.file(), hit.line() == null ? 0 : hit.line())).toList();
    }
}
