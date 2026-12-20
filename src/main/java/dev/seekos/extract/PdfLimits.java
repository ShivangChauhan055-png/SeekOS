package dev.seekos.extract;

/** Per-document ceilings. The stream cache is only one part of PDFBox's heap usage. */
public record PdfLimits(int maxMiB, int maxPages, int maxChars, int pageChars, int cacheMiB) {
    public PdfLimits {
        check("maxMiB", maxMiB, 256);
        check("maxPages", maxPages, 5000);
        check("maxChars", maxChars, 10_000_000);
        check("pageChars", pageChars, 500_000);
        check("cacheMiB", cacheMiB, 128);
    }

    public static PdfLimits configured() {
        return new PdfLimits(option("maxMiB", 32), option("maxPages", 300), option("maxChars", 1_000_000),
                option("pageChars", 64_000), option("cacheMiB", 4));
    }

    private static int option(String key, int fallback) {
        try {
            return Integer.parseInt(System.getProperty("seekos.pdf." + key, String.valueOf(fallback)));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Expected integer for seekos.pdf." + key);
        }
    }

    private static void check(String key, int value, int upper) {
        if (value < 1 || value > upper) {
            throw new IllegalArgumentException("seekos.pdf." + key + " must be between 1 and " + upper);
        }
    }
}
