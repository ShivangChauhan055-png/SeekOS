package dev.seekos.desktop;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** FX-owned after startup. Only detached snapshots are passed to the disk worker. */
final class LocalState {
    final Set<Path> stars = new LinkedHashSet<>();
    final List<Path> recent = new ArrayList<>();
    final List<String> history = new ArrayList<>();
    boolean light, collapsed, paused;
    boolean recordHistory = true;
    double x = Double.NaN, y = Double.NaN, width = 1440, height = 900, split = .38;
    boolean maximized;

    static Path home() {
        String override = System.getenv("SEEKOS_HOME");
        if (override != null && !override.isBlank()) return Path.of(override).toAbsolutePath().normalize();
        var user = Path.of(System.getProperty("user.home"));
        String os = System.getProperty("os.name");
        if (os.startsWith("Mac")) return user.resolve("Library/Application Support/SeekOS");
        if (os.startsWith("Windows")) return Path.of(System.getenv().getOrDefault("LOCALAPPDATA",
                user.resolve("AppData/Local").toString())).resolve("SeekOS");
        return Path.of(System.getenv().getOrDefault("XDG_DATA_HOME", user.resolve(".local/share").toString()))
                .resolve("seekos");
    }

    void opened(Path file) { remember(recent, file, 40); }
    void searched(String query) {
        if (recordHistory && !query.isBlank()) remember(history, query.strip(), 20);
    }

    private static <T> void remember(List<T> list, T value, int limit) {
        list.remove(value);
        list.addFirst(value);
        if (list.size() > limit) list.removeLast();
    }

    void forget(Path folder) {
        stars.removeIf(p -> p.startsWith(folder));
        recent.removeIf(p -> p.startsWith(folder));
    }

    Properties snapshot() {
        var p = new Properties();
        p.setProperty("light", "" + light);
        p.setProperty("paused", "" + paused);
        p.setProperty("history", "" + recordHistory);
        p.setProperty("collapsed", "" + collapsed);
        p.setProperty("maximized", "" + maximized);
        p.setProperty("bounds", x + " " + y + " " + width + " " + height + " " + split);
        int i = 0;
        for (Path path : stars) p.setProperty("star." + i++, path.toString());
        for (int j = 0; j < recent.size(); j++) p.setProperty("recent." + j, recent.get(j).toString());
        for (int j = 0; j < history.size(); j++) p.setProperty("query." + j, history.get(j));
        return p;
    }

    static LocalState load(Path home) throws IOException {
        var state = new LocalState();
        Path file = home.resolve("desktop.properties");
        if (Files.notExists(file)) return state;
        var p = new Properties();
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) { p.load(in); }
        state.light = Boolean.parseBoolean(p.getProperty("light"));
        state.paused = Boolean.parseBoolean(p.getProperty("paused"));
        state.recordHistory = Boolean.parseBoolean(p.getProperty("history", "true"));
        state.collapsed = Boolean.parseBoolean(p.getProperty("collapsed"));
        state.maximized = Boolean.parseBoolean(p.getProperty("maximized"));
        for (int i = 0; p.containsKey("star." + i); i++) state.stars.add(Path.of(p.getProperty("star." + i)));
        for (int i = 0; p.containsKey("recent." + i); i++) state.recent.add(Path.of(p.getProperty("recent." + i)));
        for (int i = 0; p.containsKey("query." + i); i++) state.history.add(p.getProperty("query." + i));
        try {
            String[] b = p.getProperty("bounds", "").split(" ");
            if (b.length == 5) {
                state.x = Double.parseDouble(b[0]);
                state.y = Double.parseDouble(b[1]);
                state.width = Double.parseDouble(b[2]);
                state.height = Double.parseDouble(b[3]);
                state.split = Double.parseDouble(b[4]);
            }
        } catch (NumberFormatException ignored) { /* Use default geometry after an invalid value. */ }
        return state;
    }

    static void save(Path home, Properties data) throws IOException {
        Files.createDirectories(home);
        var tmp = Files.createTempFile(home, "settings", ".tmp");
        var file = home.resolve("desktop.properties");
        try {
            try (var out = Files.newOutputStream(tmp)) { data.store(out, "SeekOS local preferences"); }
            try { Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException e) { Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(tmp); }
    }
}
