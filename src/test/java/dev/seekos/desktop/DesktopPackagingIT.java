package dev.seekos.desktop;

import org.junit.jupiter.api.Test;
import java.util.jar.JarFile;
import static org.junit.jupiter.api.Assertions.*;

class DesktopPackagingIT {
    @Test void cliContainsItsEngineAndExcludesDesktopDependencies() throws Exception {
        try (var jar = new JarFile("target/seekos.jar")) {
            assertEquals("dev.seekos.cli.SeekOsCli", jar.getManifest().getMainAttributes().getValue("Main-Class"));
            assertNotNull(jar.getEntry("org/sqlite/JDBC.class"));
            assertNotNull(jar.getEntry("org/apache/pdfbox/Loader.class"));
            assertTrue(jar.stream().noneMatch(e -> e.getName().matches(
                    "(javafx|com/sun/javafx|desktop|dev/seekos/desktop|org/fxmisc|org/reactfx)/.*")));
        }
    }
}
