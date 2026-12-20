package dev.seekos.extract;

import dev.seekos.search.Tokenizer;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.*;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

import java.io.IOException;
import java.io.Writer;
import java.util.*;

import static dev.seekos.extract.DocumentData.State.*;

/** One PDFTextStripper traversal, preserving blank page numbers without rendering pages. */
public final class PdfAnalyzer extends PDFTextStripper {
    private static final class LimitReached extends RuntimeException {}
    private final PdfLimits limits;
    private final List<DocumentData.Page> pages = new ArrayList<>();
    private final PageWriter outputBuffer = new PageWriter();
    private int glyphs;
    private int postings;

    private PdfAnalyzer(PdfLimits limits) {
        this.limits = limits;
        setLineSeparator(" ");
        setPageEnd("");
    }

    public static DocumentData analyze(RandomAccessRead input, PdfLimits limits) {
        long memory = limits.cacheMiB() * 1024L * 1024;
        var cache = MemoryUsageSetting.setupMixed(memory, memory + 128L * 1024 * 1024);
        try (var doc = Loader.loadPDF(input, () -> new ScratchFile(cache))) {
            if (doc.isEncrypted() || !doc.getCurrentAccessPermission().canExtractContent()) {
                return DocumentData.empty(ENCRYPTED);
            }
            int count = doc.getNumberOfPages();
            if (count > limits.maxPages()) return DocumentData.empty(LIMIT);
            var reader = new PdfAnalyzer(limits);
            reader.writeText(doc, reader.outputBuffer);
            reader.padTo(count);
            return new DocumentData(reader.postings == 0 ? NO_TEXT : OK, Set.of(), List.copyOf(reader.pages));
        } catch (InvalidPasswordException denied) {
            return DocumentData.empty(ENCRYPTED);
        } catch (LimitReached excessive) {
            return DocumentData.empty(LIMIT);
        } catch (IOException | RuntimeException | StackOverflowError malformed) {
            return DocumentData.empty(INVALID_PDF);
        }
    }

    @Override public void processPage(PDPage page) throws IOException {
        int number = getCurrentPageNo();
        if (number > limits.maxPages()) throw new LimitReached();
        if (Thread.currentThread().isInterrupted()) throw new IOException("Cancelled.");
        padTo(number - 1);
        glyphs = 0;
        outputBuffer.text.setLength(0);
        super.processPage(page);
        String text = outputBuffer.text.toString().replaceAll("[\\p{Cc}\\s]+", " ").strip();
        Set<String> words = Tokenizer.tokens(text);
        postings += words.size();
        if (postings > 100_000) throw new LimitReached();
        pages.add(new DocumentData.Page(number, text, words));
    }

    private void padTo(int count) {
        while (pages.size() < count) {
            pages.add(new DocumentData.Page(pages.size() + 1, "", Set.of()));
        }
    }

    @Override protected void processTextPosition(TextPosition position) {
        if (++glyphs > limits.pageChars()) throw new LimitReached();
        super.processTextPosition(position);
    }

    private final class PageWriter extends Writer {
        private final StringBuilder text = new StringBuilder();
        private int total;

        @Override public void write(char[] chars, int offset, int length) {
            if (length > limits.pageChars() - text.length() || length > limits.maxChars() - total) {
                throw new LimitReached();
            }
            text.append(chars, offset, length);
            total += length;
        }
        @Override public void flush() {}
        @Override public void close() {}
    }
}
