package dev.kimbopulus.crawler.extract;

import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HtmlLinkExtractorTest {
    private final HtmlLinkExtractor extractor = new HtmlLinkExtractor();

    @Test
    void extractsTitleAndAbsoluteLinks() {
        String html = """
                <html>
                  <head><title>Test page</title></head>
                  <body>
                    <a href="/about">About</a>
                    <a href="https://other.example/docs">Docs</a>
                    <a>No href</a>
                  </body>
                </html>
                """;

        HtmlLinkExtractor.ExtractionResult result = extractor.extract(
                URI.create("https://example.com/start"),
                html
        );

        assertEquals("Test page", result.title());
        assertEquals(
                java.util.List.of(
                        "https://example.com/about",
                        "https://other.example/docs"
                ),
                result.links()
        );
    }
}

