package dev.seekos.desktop;

import dev.seekos.search.FolderScanner;
import dev.seekos.storage.WorkspaceIndex.Hit;
import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.*;
import java.util.List;

/** Never use a display label or an unvalidated filename as an OS command. */
final class FileAccess {
    private volatile List<Path> roots = List.of();
    void authorize(List<Path> folders) { roots = List.copyOf(folders); }

    Path resolve(Hit hit) throws IOException {
        Path path = hit.path();
        if (!roots.contains(hit.root()) || !path.startsWith(hit.root())) throw new IOException("Source removed.");
        FolderScanner.checkParents(hit.singleFile() ? path.getParent() : hit.root(), path);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || !Files.isReadable(path)
                || !path.toRealPath().equals(path)) throw new IOException("Source unavailable. Check permissions and refresh.");
        return path;
    }

    void open(Hit hit, boolean reveal) throws IOException {
        Path path = resolve(hit);
        try {
            if (Desktop.isDesktopSupported()) {
                var os = Desktop.getDesktop();
                if (reveal && os.isSupported(Desktop.Action.BROWSE_FILE_DIR)) {
                    os.browseFileDirectory(path.toFile());
                    return;
                }
                if (os.isSupported(Desktop.Action.OPEN)) {
                    os.open((reveal ? path.getParent() : path).toFile());
                    return;
                }
            }
        } catch (UnsupportedOperationException | SecurityException | IllegalArgumentException e) {
            throw new IOException("Desktop action unavailable.", e);
        }
        throw new IOException("This desktop does not support that action.");
    }
}
