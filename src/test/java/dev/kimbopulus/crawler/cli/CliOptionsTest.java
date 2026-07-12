package dev.kimbopulus.crawler.cli;

import dev.kimbopulus.crawler.config.CrawlMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CliOptionsTest {
    @Test
    void parsesCrawlerSettings() {
        CliOptions options = CliOptions.parse(new String[]{
                "https://example.com",
                "--depth", "3",
                "--pages", "50",
                "--mode", "fixed",
                "--concurrency", "8",
                "--per-domain", "2",
                "--same-host", "false",
                "--output", "results"
        });

        assertEquals(3, options.config().maxDepth());
        assertEquals(50, options.config().maxPages());
        assertEquals(CrawlMode.FIXED, options.config().mode());
        assertEquals(8, options.config().maxConcurrency());
        assertEquals(2, options.config().maxConcurrencyPerDomain());
        assertFalse(options.config().sameHostOnly());
        assertEquals("results", options.outputDirectory().toString());
    }

    @Test
    void rejectsUnknownOptions() {
        assertThrows(IllegalArgumentException.class, () -> CliOptions.parse(new String[]{
                "https://example.com",
                "--unknown", "value"
        }));
    }
}

