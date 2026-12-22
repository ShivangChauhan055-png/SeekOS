package dev.seekos.desktop;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Plain entry point for the native launcher. The command-line JAR has its own main class. */
public final class DesktopLauncher {
    static final String VERSION = version();

    private DesktopLauncher() {}

    private static String version() {
        try (var stream = DesktopLauncher.class.getResourceAsStream("/desktop/version.properties")) {
            var properties = new Properties();
            properties.load(Objects.requireNonNull(stream, "Missing desktop version"));
            return Objects.requireNonNull(properties.getProperty("version"));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read desktop version.", e);
        }
    }

    // Diagnostics must never write into a previous library or the default profile.
    static Path freshHome(String directory) throws IOException {
        if (directory == null || !Path.of(directory).isAbsolute()) {
            throw new IOException("Set SEEKOS_HOME to an unused absolute path.");
        }
        return Files.createDirectory(Path.of(directory).normalize());
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && (args[0].equals("--self-test") || args[0].equals("--smoke-window"))) {
            Path home = freshHome(System.getenv("SEEKOS_HOME"));
            if (args[0].equals("--self-test")) {
                PackageProbe.verify(home);
            } else {
                SeekApplication.main(args);
                if (!SeekApplication.windowVerified || !Files.isRegularFile(home.resolve("index.sqlite"))) {
                    throw new IOException("Desktop startup did not complete.");
                }
            }
            Files.writeString(home.resolve("passed.txt"), "SeekOS " + VERSION + " " + args[0] + " PASS",
                    StandardOpenOption.CREATE_NEW);
            return;
        }
        SeekApplication.main(args);
    }
}
