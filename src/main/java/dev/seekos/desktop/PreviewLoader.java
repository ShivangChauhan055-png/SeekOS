package dev.seekos.desktop;

import dev.seekos.extract.PdfLimits;
import dev.seekos.search.FolderScanner;
import dev.seekos.storage.WorkspaceIndex.Hit;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.*;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.regex.Pattern;

/** Blocking reader for a single background preview lane. Never keep a document open between requests. */
final class PreviewLoader {
    record Source(String content, int lines) {}
    record Mark(float x, float y, float width, float height) {}
    record Page(int number, int total, int width, int height, int[] pixels, String text,
                List<Mark> marks, double scale) {}

    private final FileAccess access;
    PreviewLoader(FileAccess access) { this.access = access; }

    Source source(Hit hit) throws IOException {
        var lines = new FolderScanner().read(access.resolve(hit)).lines();
        return new Source(String.join("\n", lines), lines.size());
    }

    String snippet(Hit hit) {
        try {
            var lines = new FolderScanner().read(access.resolve(hit)).lines();
            int line = hit.result().line() == null ? 1 : hit.result().line();
            if (line > lines.size()) return lines.isEmpty() ? "Empty file" : "Refresh to update this result";
            String s = lines.get(line - 1).strip().replaceFirst("^(//|#+)\\s*", "");
            return s.length() > 250 ? s.substring(0, 250) + "…" : s;
        } catch (IOException e) { return "Source unavailable"; }
    }

    Page page(Hit hit, int number, int pixelWidth, Set<String> words) throws IOException {
        Path file = access.resolve(hit);
        var before = attributes(file);
        var limits = PdfLimits.configured();
        if (before.size() > limits.maxMiB() * 1048576L) throw new IOException("PDF exceeds the file size limit.");
        long cache = limits.cacheMiB() * 1048576L;
        try (var input = new RandomAccessReadBufferedFile(file);
             var doc = Loader.loadPDF(input, () -> new ScratchFile(MemoryUsageSetting.setupMixed(cache, cache + 134217728)))) {
            if (doc.isEncrypted() || !doc.getCurrentAccessPermission().canExtractContent()) {
                throw new IOException("Encrypted PDF. Choose an unlocked copy.");
            }
            int total = doc.getNumberOfPages();
            if (total > limits.maxPages()) throw new IOException("PDF exceeds the page limit.");
            if (number < 1 || number > total) throw new IOException("Page unavailable. Refresh the folder.");
            var page = doc.getPage(number - 1);
            var box = page.getCropBox();
            boolean side = page.getRotation() % 180 != 0;
            double w = side ? box.getHeight() : box.getWidth();
            double h = side ? box.getWidth() : box.getHeight();
            double scale = Math.min(Math.min(pixelWidth / w, 5200 / Math.max(w, h)), Math.sqrt(6_000_000 / (w * h)));
            if (!(scale > 0 && scale <= 100 && w * scale >= 1 && h * scale >= 1)) {
                throw new IOException("Unsupported PDF page dimensions.");
            }
            boolean basic = page.getRotation() == 0 && box.getLowerLeftX() == 0 && box.getLowerLeftY() == 0;
            var stripper = new PageText(number, limits.pageChars(), basic ? words : Set.of());
            String text = stripper.getText(doc).strip();
            if (Thread.currentThread().isInterrupted()) throw new IOException("Preview cancelled.");
            var renderer = new PDFRenderer(doc);
            renderer.setSubsamplingAllowed(true);
            var image = renderer.renderImage(number - 1, (float) scale);
            try {
                var after = attributes(access.resolve(hit));
                if (before.size() != after.size() || !before.lastModifiedTime().equals(after.lastModifiedTime())
                        || !Objects.equals(before.fileKey(), after.fileKey())) {
                    throw new IOException("PDF changed. Refresh to read the latest version.");
                }
                int width = image.getWidth(), height = image.getHeight();
                return new Page(number, total, width, height, image.getRGB(0, 0, width, height, null, 0, width),
                        text, List.copyOf(stripper.marks), scale);
            } finally { image.flush(); }
        } catch (InvalidPasswordException denied) {
            throw new IOException("Password-protected PDF.");
        } catch (RuntimeException | StackOverflowError invalid) {
            throw new IOException("Cannot render this PDF safely.", invalid);
        }
    }

    private static BasicFileAttributes attributes(Path path) throws IOException {
        return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    }

    /** Only mark simple horizontal, one-glyph-per-character runs. Ambiguous runs use the indexed excerpt. */
    private static final class PageText extends PDFTextStripper {
        private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{M}\\p{N}_]+");
        private final List<Mark> marks = new ArrayList<>();
        private final Set<String> words;
        private final int cap;
        private int glyphs, chars;

        PageText(int number, int cap, Set<String> words) {
            setStartPage(number);
            setEndPage(number);
            this.cap = cap;
            this.words = words;
        }

        @Override protected void processTextPosition(TextPosition p) {
            if (++glyphs > cap || Thread.currentThread().isInterrupted()) throw new IllegalStateException();
            super.processTextPosition(p);
        }

        @Override protected void writeString(String text, List<TextPosition> positions) throws IOException {
            if ((chars += text.length()) > cap) throw new IOException("Page text exceeds the preview limit.");
            super.writeString(text, positions);
            if (words.isEmpty() || text.length() != positions.size()) return;
            for (int i = 0; i < text.length(); i++) {
                var p = positions.get(i);
                if (p.getDir() != 0 || !p.getUnicode().equals(text.substring(i, i + 1))) return;
            }
            var m = WORD.matcher(text);
            while (m.find() && marks.size() < 500) {
                if (!words.contains(m.group().toLowerCase(Locale.ROOT))) continue;
                var a = positions.get(m.start());
                var b = positions.get(m.end() - 1);
                float height = a.getHeightDir() * 1.55f;
                float width = b.getXDirAdj() + b.getWidthDirAdj() - a.getXDirAdj();
                if (height > 0 && width > 0 && Math.abs(a.getYDirAdj() - b.getYDirAdj()) < .5) {
                    marks.add(new Mark(a.getXDirAdj(), a.getYDirAdj() - height, width, height * 1.27f));
                }
            }
        }
    }
}
