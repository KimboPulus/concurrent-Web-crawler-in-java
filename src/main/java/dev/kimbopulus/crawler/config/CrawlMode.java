package dev.kimbopulus.crawler.config;

public enum CrawlMode {
    SINGLE,
    FIXED,
    VIRTUAL;

    public static CrawlMode from(String value) {
        return switch (value.toLowerCase()) {
            case "single" -> SINGLE;
            case "fixed" -> FIXED;
            case "virtual" -> VIRTUAL;
            default -> throw new IllegalArgumentException("Unknown crawl mode: " + value);
        };
    }
}

