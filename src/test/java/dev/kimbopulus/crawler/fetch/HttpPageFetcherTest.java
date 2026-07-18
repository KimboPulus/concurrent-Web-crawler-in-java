package dev.kimbopulus.crawler.fetch;

import com.sun.net.httpserver.HttpServer;
import dev.kimbopulus.crawler.config.CrawlMode;
import dev.kimbopulus.crawler.config.CrawlerConfig;
import dev.kimbopulus.crawler.model.FailureType;
import dev.kimbopulus.crawler.model.FetchResult;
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
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpPageFetcherTest {
    private HttpServer server;
    private URI baseUrl;
    private final AtomicInteger flakyRequests = new AtomicInteger();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/html", exchange -> {
            byte[] body = "<html><title>Hello</title></html>".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/large", exchange -> {
            byte[] body = "x".repeat(200).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/plain");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/missing", exchange -> {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.createContext("/slow", exchange -> {
            try {
                Thread.sleep(400);
                byte[] body = "slow".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.createContext("/flaky", exchange -> {
            int attempt = flakyRequests.incrementAndGet();
            if (attempt < 3) {
                exchange.sendResponseHeaders(503, -1);
            } else {
                byte[] body = "<html><title>Recovered</title></html>"
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "text/html");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.start();
        baseUrl = URI.create("http://localhost:" + server.getAddress().getPort());
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void fetchesHtmlAndKeepsResponseMetadata() {
        FetchResult result = fetcher(1_000).fetch(baseUrl.resolve("/html"));

        assertTrue(result.succeeded());
        assertTrue(result.isHtml());
        assertEquals(200, result.statusCode());
        assertTrue(result.body().contains("Hello"));
    }

    @Test
    void rejectsBodiesAboveTheSizeLimit() {
        FetchResult result = fetcher(50).fetch(baseUrl.resolve("/large"));

        assertEquals(FailureType.TOO_LARGE, result.failureType());
        assertNull(result.body());
    }

    @Test
    void classifiesHttpErrors() {
        FetchResult result = fetcher(1_000).fetch(baseUrl.resolve("/missing"));

        assertEquals(FailureType.HTTP_ERROR, result.failureType());
        assertEquals(404, result.statusCode());
    }

    @Test
    void classifiesRequestTimeouts() {
        FetchResult result = fetcher(1_000, Duration.ofMillis(100))
                .fetch(baseUrl.resolve("/slow"));

        assertEquals(FailureType.TIMEOUT, result.failureType());
    }

    @Test
    void retriesTemporaryServerFailuresWithinTheConfiguredBound() {
        FetchResult result = fetcher(1_000).fetch(baseUrl.resolve("/flaky"));

        assertTrue(result.succeeded());
        assertEquals(3, flakyRequests.get());
        assertTrue(result.body().contains("Recovered"));
    }

    private HttpPageFetcher fetcher(long maxBytes) {
        return fetcher(maxBytes, Duration.ofSeconds(2));
    }

    private HttpPageFetcher fetcher(long maxBytes, Duration requestTimeout) {
        CrawlerConfig config = new CrawlerConfig(
                List.of(baseUrl),
                1,
                10,
                2,
                1,
                requestTimeout,
                Duration.ofSeconds(5),
                Duration.ZERO,
                Duration.ZERO,
                Set.of(),
                true,
                maxBytes,
                2,
                "test-agent",
                CrawlMode.SINGLE
        );
        return new HttpPageFetcher(config);
    }
}
