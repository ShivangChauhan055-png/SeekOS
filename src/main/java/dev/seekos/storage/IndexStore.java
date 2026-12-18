package dev.seekos.storage;

import dev.seekos.search.TextIndex;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** One explicit refresh affects one root. A query sees all committed roots. */
public interface IndexStore {
    record Refresh(long folderId, int added, int changed, int skipped, int unchanged, int deleted) {}

    Refresh refresh(Path directory) throws IOException;
    List<TextIndex.Hit> search(String query) throws IOException;
}
