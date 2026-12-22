package dev.seekos.desktop;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ReleaseTest {
    @TempDir Path temp;

    @Test void versionIsFilteredFromProjectAndMatchesAbout() throws Exception {
        var doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(Path.of("pom.xml").toFile());
        var version = doc.getElementsByTagName("version").item(0).getTextContent();
        assertTrue(version.matches("\\d+\\.\\d+\\.\\d+"));
        assertEquals(version, DesktopLauncher.VERSION);
        assertTrue(Files.readString(Path.of("src/main/java/dev/seekos/desktop/Dialogs.java"))
                .contains("DesktopLauncher.VERSION"));
    }

    @Test void nativeIconsHaveMultipleSizesAndValidContainers() throws Exception {
        Path dir = Path.of("packaging/icons");
        var png = ImageIO.read(dir.resolve("SeekOS.png").toFile());
        assertEquals(512, png.getWidth());
        assertEquals(png.getWidth(), png.getHeight());
        var ico = ByteBuffer.wrap(Files.readAllBytes(dir.resolve("SeekOS.ico"))).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(1, ico.getShort(2));
        var sizes = new HashSet<Integer>();
        for (int i = 0; i < ico.getShort(4); i++) {
            int offset = 6 + 16 * i;
            int width = Byte.toUnsignedInt(ico.get(offset));
            sizes.add(width == 0 ? 256 : width);
            assertTrue(ico.getInt(offset + 12) + ico.getInt(offset + 8) <= ico.limit());
        }
        assertTrue(sizes.containsAll(List.of(16, 32, 48, 128, 256)));
        var apple = ByteBuffer.wrap(Files.readAllBytes(dir.resolve("SeekOS.icns")));
        assertEquals(0x69636e73, apple.getInt());
        assertEquals(apple.limit(), apple.getInt());
        boolean retina = false;
        while (apple.hasRemaining()) {
            int start = apple.position();
            retina |= apple.getInt() == 0x69633130; // ic10, 1024 × 1024
            int length = apple.getInt();
            assertTrue(length > 8);
            apple.position(start + length);
        }
        assertTrue(retina);
    }

    @Test void syntheticProbeUsesTheCompleteEngineAndNoDisplay() throws Exception {
        PackageProbe.verify(temp);
        assertTrue(Files.size(temp.resolve("index.sqlite")) > 0);
        assertFalse(Files.exists(temp.resolve("desktop.properties")));
    }

    @Test void syntheticProbeHandlesAnAliasedProfilePath() throws Exception {
        // A redundant "." exercises the two spellings without requiring symlink privileges.
        PackageProbe.verify(temp.resolve("."));
        assertTrue(Files.size(temp.resolve("index.sqlite")) > 0);
    }

    @Test void diagnosticsNeverClaimAnExistingProfile() throws Exception {
        Path path = Files.writeString(temp.resolve("index.sqlite"), "sentinel");
        assertThrows(IOException.class, () -> DesktopLauncher.freshHome(temp.toString()));
        assertThrows(IOException.class, () -> DesktopLauncher.freshHome(null));
        assertThrows(IOException.class, () -> DesktopLauncher.freshHome("relative"));
        assertEquals("sentinel", Files.readString(path));
        assertEquals(temp.resolve("new"), DesktopLauncher.freshHome(temp.resolve("new").toString()));
    }
}
