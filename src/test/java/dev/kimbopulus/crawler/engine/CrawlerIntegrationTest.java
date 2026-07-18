package dev.kimbopulus.crawler.engine;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.kimbopulus.crawler.config.CrawlMode;
import dev.kimbopulus.crawler.config.CrawlerConfig;
import dev.kimbopulus.crawler.model.FailureType;
import dev.kimbopulus.crawler.model.PageRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrawlerIntegrationTest {
    private HttpServer server;
    private URI root;

    @BeforeEach
    void startSite() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> html(exchange, """
                <html><title>Home</title><body>
                  <a href="/a">A</a>
                  <a href="/a#duplicate">A duplicate</a>
                  <a href="/missing">Missing</a>
                  <a href="/image">Image</a>
                  <a href="/large">Large</a>
                  <a href="/redirect">Redirect</a>
                  <a href="https://outside.example/page">Outside</a>
                  <a href="/manual.pdf">Download</a>
                </body></html>
                """));
        server.createContext("/a", exchange -> html(exchange,
                "<html><title>A</title><a href='/b'>B</a><a href='/'>Home</a></html>"));
        server.createContext("/b", exchange -> html(exchange,
                "<html><title>B</title><a href='/'>Home</a></html>"));
        server.createContext("/missing", exchange -> {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.createContext("/image", exchange -> bytes(
                exchange,
                200,
                "image/png",
                new byte[]{1, 2, 3, 4}
        ));
        server.createContext("/large", exchange -> bytes(
                exchange,
                200,
                "text/html",
                "x".repeat(2_000).getBytes(StandardCharsets.UTF_8)
        ));
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", "/final");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/final", exchange -> html(exchange,
                "<html><title>Final</title></html>"));
        server.start();
        root = URI.create("http://localhost:" + server.getAddress().getPort() + "/");
    }

    @AfterEach
    void stopSite() {
        server.stop(0);
    }

    @Test
    void crawlsARealLocalSiteEndToEnd() {
        CrawlerConfig config = new CrawlerConfig(
                List.of(root),
                2,
                20,
                4,
                2,
                Duration.ofSeconds(2),
                Duration.ofSeconds(10),
                Duration.ZERO,
                Duration.ZERO,
                Set.of(),
                true,
                500,
                1,
                "integration-test",
                CrawlMode.VIRTUAL
        );

        CrawlReport report = new CrawlerEngine(config).crawl();

        assertEquals(CrawlStopReason.FRONTIER_EXHAUSTED, report.stopReason());
        assertEquals(7, report.pages().size());
        assertEquals(1, report.stats().skippedNonHtmlResources());
        assertEquals(2, report.stats().failedPages());
        assertTrue(report.stats().duplicateUrls() >= 2);
        assertTrue(report.stats().skippedByPolicy() >= 2);
        assertPageFailure(report, "/missing", FailureType.HTTP_ERROR);
        assertPageFailure(report, "/large", FailureType.TOO_LARGE);
        assertTrue(report.pages().stream().anyMatch(page ->
                page.requestedUrl().getPath().equals("/redirect")
                        && page.finalUrl().getPath().equals("/final")
                        && page.title().equals("Final")));
    }

    private void assertPageFailure(
            CrawlReport report,
            String path,
            FailureType failureType
    ) {
        PageRecord page = report.pages().stream()
                .filter(record -> record.requestedUrl().getPath().equals(path))
                .findFirst()
                .orElseThrow();
        assertEquals(failureType, page.failureType());
    }

    private void html(HttpExchange exchange, String html) throws IOException {
        bytes(exchange, 200, "text/html; charset=UTF-8",
                html.getBytes(StandardCharsets.UTF_8));
    }

    private void bytes(
            HttpExchange exchange,
            int status,
            String contentType,
            byte[] body
    ) throws IOException {
        exchange.getResponseHeaders().add("Content-Type", contentType);
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
