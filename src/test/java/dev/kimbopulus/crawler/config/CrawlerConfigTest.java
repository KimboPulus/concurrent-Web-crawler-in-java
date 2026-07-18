package dev.kimbopulus.crawler.config;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertThrows;

class CrawlerConfigTest {
    @Test
    void rejectsPerDomainLimitAboveGlobalLimit() {
        assertThrows(IllegalArgumentException.class, () -> new CrawlerConfig(
                List.of(URI.create("https://example.com")),
                2,
                10,
                2,
                3,
                Duration.ofSeconds(1),
                Duration.ofSeconds(5),
                Duration.ZERO,
                Duration.ZERO,
                Set.of(),
                true,
                1_000,
                2,
                "test",
                CrawlMode.FIXED
        ));
    }
}

