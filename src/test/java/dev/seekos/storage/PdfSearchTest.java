package dev.seekos.storage;

import dev.seekos.extract.DocumentData;
import dev.seekos.extract.PdfAnalyzer;
import dev.seekos.extract.PdfLimits;
import dev.seekos.indexing.IndexingConfig;
import dev.seekos.indexing.IndexingStats;
import dev.seekos.search.SearchResult;
import dev.seekos.watch.IndexingService;
import org.apache.pdfbox.io.RandomAccessReadBufferedFile;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import java.sql.DriverManager;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

import static dev.seekos.extract.DocumentData.State.*;
import static org.junit.jupiter.api.Assertions.*;

class PdfSearchTest {
    @TempDir Path temp;
    private Path root, db, pdf;
    private SqliteIndexStore store;

    @BeforeEach void setup() throws IOException {
        root = Files.createDirectory(temp.resolve("Exam revision")).toRealPath();
        db = temp.resolve("index.sqlite");
        store = new SqliteIndexStore(db);
        pdf = root.resolve("Résumé notes.PDF");
    }

    private void save(PDDocument doc) throws IOException {
        try (var output = Files.newOutputStream(pdf)) {
            doc.save(output);
        }
    }

    private void write(String... pages) throws IOException {
        try (var doc = new PDDocument()) {
            var font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (String text : pages) {
                var page = new PDPage();
                doc.addPage(page);
                if (text.isEmpty()) continue;
                try (var stream = new PDPageContentStream(doc, page)) {
                    stream.beginText();
                    stream.setFont(font, 12);
                    stream.newLineAtOffset(20, 700);
                    stream.showText(text);
                    stream.endText();
                }
            }
            save(doc);
        }
    }

    private DocumentData read(PdfLimits limits) throws IOException {
        try (var input = new RandomAccessReadBufferedFile(pdf)) {
            return PdfAnalyzer.analyze(input, limits);
        }
    }

    @Test void countsBlankPagesAndKeepsPageLocalAnd() throws Exception {
        write("", "Deadlock deadlock", "", "Locks and DEADLOCK", "Locks");
        store.refresh(root);
        var hits = store.searchDetailed("type:PDF deadLOCK");
        assertEquals(List.of(2, 4), hits.stream().map(SearchResult::page).toList());
        assertNull(hits.getFirst().line());
        assertEquals(pdf.getFileName().toString(), hits.getFirst().fileName());
        assertEquals(1, store.search("type:pdf").size());
        assertEquals(4, store.searchDetailed("deadlock locks").getFirst().page());
        assertEquals(1, store.search("deadlock locks").size());
    }

    @Test void previewSurvivesRestartAndSourceMove() throws Exception {
        write("before ".repeat(30) + "Needle " + "after ".repeat(30));
        Files.writeString(root.resolve("index.txt"), "Needle");
        store.refresh(root);
        Files.move(pdf, temp.resolve("moved.pdf"));
        var reopened = new SqliteIndexStore(db);
        assertEquals(2, reopened.search("needle").size());
        var hit = reopened.searchDetailed("needle type:pdf").getFirst();
        assertTrue(hit.preview().contains("Needle"));
        assertTrue(hit.preview().length() <= 162);
        assertEquals(1, hit.page());
    }

    @Test void refreshReplacesPagesAndDeletesOrphanTermsOnly() throws Exception {
        write("shared obsolete", "obsolete");
        Files.writeString(root.resolve("keep.md"), "shared");
        store.refresh(root);
        assertEquals(2, store.refresh(root).unchanged());
        write("updated");
        assertEquals(1, store.refresh(root).changed());
        assertTrue(store.search("obsolete").isEmpty());
        assertEquals("updated", store.searchDetailed("updated").getFirst().preview());
        Files.delete(pdf);
        assertEquals(1, store.refresh(root).deleted());
        assertEquals(1, store.search("shared").size());
        try (var conn = DriverManager.getConnection("jdbc:sqlite:" + db); var sql = conn.createStatement()) {
            for (String table : List.of("pdf_pages", "page_postings", "terms WHERE word <> 'shared'")) {
                try (var rows = sql.executeQuery("SELECT count(*) FROM " + table)) {
                    assertTrue(rows.next());
                    assertEquals(0, rows.getInt(1), table);
                }
            }
            try (var rows = sql.executeQuery("PRAGMA foreign_key_check")) {
                assertFalse(rows.next());
            }
        }
    }

    @Test void emptyAndImageOnlyPagesProduceNoInventedText() throws Exception {
        write();
        assertEquals(NO_TEXT, read(PdfLimits.configured()).state());
        try (var doc = new PDDocument()) {
            var page = new PDPage();
            doc.addPage(page);
            try (var stream = new PDPageContentStream(doc, page)) {
                var image = new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB);
                stream.drawImage(LosslessFactory.createFromImage(doc, image), 10, 10);
            }
            save(doc);
        }
        assertEquals(NO_TEXT, read(PdfLimits.configured()).state());
        assertEquals(1, store.refresh(root).added());
        assertTrue(store.search("image").isEmpty());
        assertEquals(1, store.search("type:pdf").size());
    }

    @Test void encryptedReplacementCannotLeakPreviousPreview() throws Exception {
        write("formerly");
        store.refresh(root);
        try (var doc = new PDDocument()) {
            doc.addPage(new PDPage());
            doc.protect(new StandardProtectionPolicy("test-owner", "test-reader", new AccessPermission()));
            save(doc);
        }
        assertEquals(ENCRYPTED, read(PdfLimits.configured()).state());
        assertEquals(1, store.refresh(root).deleted());
        assertTrue(store.search("formerly").isEmpty());
        assertTrue(store.search("type:pdf").isEmpty());
    }

    @Test void corruptAndUnsupportedInputsDoNotBlockHealthyFiles() throws Exception {
        Files.writeString(pdf, "%PDF-1.7\n1 0 obj");
        Files.writeString(root.resolve("other.pdf"), "unrelated text");
        Files.createFile(root.resolve("zero.pdf"));
        Files.writeString(root.resolve("working.md"), "healthy");
        var stats = new IndexingStats();
        try (var writer = new DatabaseWriter(db, IndexingConfig.defaults(), stats)) {
            assertEquals(1, writer.refresh(root).added());
        }
        assertEquals(1, store.search("healthy").size());
        assertTrue(store.search("unrelated").isEmpty());
        assertTrue(store.search("type:pdf").isEmpty());
        assertTrue(stats.diagnostics().containsKey("INVALID_PDF"));
        write("recovered");
        assertEquals(1, store.refresh(root).added());
        assertEquals(1, store.search("recovered").size());
    }

    @Test void pageAndOutputCeilingsRejectTheWholeDocument() throws Exception {
        write("abcdef", "ghijkl");
        for (var limits : List.of(new PdfLimits(1, 1, 100, 100, 1),
                new PdfLimits(1, 3, 10, 100, 1), new PdfLimits(1, 3, 100, 5, 1))) {
            var data = read(limits);
            assertEquals(LIMIT, data.state());
            assertTrue(data.pages().isEmpty());
        }
        assertThrows(IllegalArgumentException.class, () -> new PdfLimits(0, 2, 10, 1, 1));
    }

    @Test void byteCeilingAppliesBeforeLoading() throws Throwable {
        Files.write(pdf, new byte[1024 * 1024 + 1]);
        withLimit("maxMiB", () -> {
            var stats = new IndexingStats();
            try (var writer = new DatabaseWriter(db, IndexingConfig.defaults(), stats)) {
                assertEquals(0, writer.refresh(root).added());
            }
            assertTrue(stats.diagnostics().containsKey("LIMIT"));
        });
    }

    @Test void stricterSettingsInvalidateAnUnchangedPdf() throws Throwable {
        write("first", "second");
        store.refresh(root);
        withLimit("maxPages", () -> assertEquals(1, store.refresh(root).deleted()));
        assertTrue(store.search("second").isEmpty());
        assertEquals(1, store.refresh(root).added());
    }

    private void withLimit(String name, org.junit.jupiter.api.function.Executable action) throws Throwable {
        String key = "seekos.pdf." + name;
        String old = System.setProperty(key, "1");
        try {
            action.execute();
        } finally {
            if (old == null) System.clearProperty(key);
            else System.setProperty(key, old);
        }
    }

    @Test @Timeout(100) void watcherHandlesBothFormatsWithoutExplicitRefresh() throws Exception {
        try (var watcher = new IndexingService(List.of(root), db, new IndexingConfig(2, 2, 60, 300), s -> {})) {
            watcher.start();
            until(() -> watcher.state() == IndexingService.State.WATCHING);
            Path code = Files.writeString(root.resolve("Map.java"), "class Map { HashMap m; }");
            write("before");
            until(() -> store.search("uses:HashMap").size() == 1 && store.search("before").size() == 1);
            Files.writeString(code, "class App { void start(){ run(); } }");
            write("", "after");
            until(() -> store.search("calls:run").size() == 1 && store.searchDetailed("after").stream()
                    .anyMatch(hit -> hit.page() == 2));
            assertTrue(store.search("uses:HashMap").isEmpty());
            assertTrue(store.search("before").isEmpty());
            Path renamed = Files.move(pdf, root.resolve("new.pdf"));
            Path app = Files.move(code, root.resolve("App.java"));
            until(() -> renamed("after", "new.pdf") && renamed("class:App", "App.java"));
            Files.delete(renamed);
            Files.delete(app);
            until(() -> store.search("type:pdf").isEmpty() && store.search("calls:run").isEmpty());
        }
    }

    private boolean renamed(String query, String name) throws IOException {
        var hits = store.searchDetailed(query);
        return hits.size() == 1 && hits.getFirst().fileName().equals(name);
    }

    private void until(Callable<Boolean> ready) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(18);
        do {
            if (ready.call()) return;
            Thread.sleep(50);
        } while (System.nanoTime() < deadline);
        fail("Watcher did not publish the expected snapshot.");
    }
}
