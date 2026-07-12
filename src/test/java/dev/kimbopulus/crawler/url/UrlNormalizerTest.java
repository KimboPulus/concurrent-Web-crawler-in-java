package dev.kimbopulus.crawler.url;

import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UrlNormalizerTest {
    private final UrlNormalizer normalizer = new UrlNormalizer();

    @Test
    void resolvesRelativeLinksAndRemovesFragments() {
        URI result = normalizer.normalize(
                URI.create("https://Example.com/docs/start"),
                "../about/#team"
        ).orElseThrow();

        assertEquals("https://example.com/about", result.toString());
    }

    @Test
    void removesDefaultPortsAndTrailingSlashes() {
        URI result = normalizer.normalize(URI.create("HTTPS://EXAMPLE.COM:443/about/"))
                .orElseThrow();

        assertEquals("https://example.com/about", result.toString());
    }

    @Test
    void removesTrackingParametersButKeepsUsefulQueryData() {
        URI result = normalizer.normalize(
                URI.create("https://example.com/search?q=java&utm_source=test&gclid=123")
        ).orElseThrow();

        assertEquals("https://example.com/search?q=java", result.toString());
    }

    @Test
    void rejectsUnsupportedSchemes() {
        assertTrue(normalizer.normalize(URI.create("mailto:test@example.com")).isEmpty());
        assertTrue(normalizer.normalize(URI.create("javascript:void(0)")).isEmpty());
    }

    @Test
    void treatsRootAsAStableUrl() {
        URI result = normalizer.normalize(URI.create("https://example.com"))
                .orElseThrow();

        assertEquals("https://example.com/", result.toString());
    }
}
