package dev.seekos.desktop;

import org.junit.jupiter.api.Test;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import static org.junit.jupiter.api.Assertions.*;

class DistributionIT {
    @Test void unshadedContentsAndCliAreSeparate() throws Exception {
        // The ordinary build also retains the original pre-shade artifact.
        try (var original = new JarFile("target/original-seekos.jar");
             var cli = new JarFile("target/seekos.jar")) {
            for (String entry : List.of("dev/seekos/desktop/DesktopLauncher.class", "desktop/version.properties",
                    "desktop/SeekOS.png", "desktop/seekos.css", "desktop/demo/Study notes/DSA/Algorithms.pdf")) {
                assertNotNull(original.getEntry(entry), entry);
                assertNull(cli.getEntry(entry), entry);
            }
            assertNotNull(cli.getEntry("META-INF/services/java.sql.Driver"));
        }
    }

    @Test void launcherAndClasspathUseProductionDependenciesOnly() throws Exception {
        var desktop = Path.of("target/seekos-desktop.jar");
        if (!Boolean.getBoolean("seekos.distribution")) {
            assertTrue(Files.readString(Path.of("pom.xml")).contains("dev.seekos.desktop.DesktopLauncher"));
            return;
        }
        try (var jar = new JarFile(desktop.toFile())) {
            var manifest = jar.getManifest().getMainAttributes();
            assertEquals("dev.seekos.desktop.DesktopLauncher", manifest.getValue("Main-Class"));
            assertNotNull(jar.getEntry("dev/seekos/desktop/SeekApplication.class"));
            assertEquals(9, jar.stream().filter(e -> e.getName().startsWith("desktop/demo/") && !e.isDirectory()).count());
            var cp = manifest.getValue("Class-Path");
            for (String dep : List.of("javafx-base", "javafx-controls", "javafx-graphics", "sqlite-jdbc",
                    "javaparser-core", "pdfbox", "richtextfx", "reactfx", "flowless", "undofx", "wellbehavedfx")) {
                assertTrue(cp.contains("/" + dep + "/"), dep);
            }
            assertFalse(cp.contains("junit"));
            assertFalse(cp.contains("seekos.jar"));
            assertFalse(cp.contains(".."));
        }
    }
}
