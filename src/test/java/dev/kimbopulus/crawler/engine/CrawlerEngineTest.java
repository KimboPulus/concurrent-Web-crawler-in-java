package dev.kimbopulus.crawler.engine;

import dev.kimbopulus.crawler.config.CrawlMode;
import dev.kimbopulus.crawler.config.CrawlerConfig;
import dev.kimbopulus.crawler.extract.HtmlLinkExtractor;
import dev.kimbopulus.crawler.fetch.PageFetcher;
import dev.kimbopulus.crawler.model.FailureType;
import dev.kimbopulus.crawler.model.FetchResult;
import dev.kimbopulus.crawler.url.UrlNormalizer;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrawlerEngineTest {
    private static final URI ROOT = URI.create("https://example.com/");

    @Test
    void crawlsBreadthFirstWithoutRevisitingPages() {
        PageFetcher fetcher = fakeFetcher(Map.of(
                ROOT, html("<a href='/a'>A</a><a href='/b'>B</a>"),
                ROOT.resolve("/a"), html("<a href='/b'>B again</a><a href='/deep'>Deep</a>"),
                ROOT.resolve("/b"), html("<a href='/'>Home</a>"),
                ROOT.resolve("/deep"), html("")
        ));
        CrawlerEngine engine = new CrawlerEngine(
                config(2, 10),
                fetcher,
                new HtmlLinkExtractor(),
                new UrlNormalizer()
        );

        CrawlReport report = engine.crawl();

        assertEquals(CrawlStopReason.FRONTIER_EXHAUSTED, report.stopReason());
        assertEquals(4, report.pages().size());
        assertEquals(4, report.stats().completedFetches());
        assertEquals(2, report.stats().duplicateUrls());
        assertTrue(report.pages().stream().anyMatch(page ->
                page.requestedUrl().equals(ROOT.resolve("/deep")) && page.depth() == 2));
    }

    @Test
    void respectsMaximumDepth() {
        PageFetcher fetcher = fakeFetcher(Map.of(
                ROOT, html("<a href='/a'>A</a>"),
                ROOT.resolve("/a"), html("<a href='/deep'>Deep</a>"),
                ROOT.resolve("/deep"), html("")
        ));

        CrawlReport report = new CrawlerEngine(
                config(1, 10),
                fetcher,
                new HtmlLinkExtractor(),
                new UrlNormalizer()
        ).crawl();

        assertEquals(2, report.pages().size());
        assertTrue(report.pages().stream().noneMatch(page ->
                page.requestedUrl().equals(ROOT.resolve("/deep"))));
    }

    @Test
    void stopsAtThePageLimit() {
        PageFetcher fetcher = fakeFetcher(Map.of(
                ROOT, html("<a href='/a'>A</a><a href='/b'>B</a>"),
                ROOT.resolve("/a"), html(""),
                ROOT.resolve("/b"), html("")
        ));

        CrawlReport report = new CrawlerEngine(
                config(2, 2),
                fetcher,
                new HtmlLinkExtractor(),
                new UrlNormalizer()
        ).crawl();

        assertEquals(CrawlStopReason.PAGE_LIMIT, report.stopReason());
        assertEquals(2, report.pages().size());
    }

    @Test
    void fixedPoolWaitsForActiveTasksToDiscoverMoreWork() {
        AtomicInteger active = new AtomicInteger();
        AtomicInteger maximumActive = new AtomicInteger();
        Map<URI, String> pages = Map.of(
                ROOT, html("<a href='/a'>A</a><a href='/b'>B</a><a href='/c'>C</a>"),
                ROOT.resolve("/a"), html("<a href='/deep-a'>Deep A</a>"),
                ROOT.resolve("/b"), html("<a href='/deep-b'>Deep B</a>"),
                ROOT.resolve("/c"), html(""),
                ROOT.resolve("/deep-a"), html(""),
                ROOT.resolve("/deep-b"), html("")
        );
        PageFetcher fetcher = url -> {
            int current = active.incrementAndGet();
            maximumActive.accumulateAndGet(current, Math::max);
            try {
                Thread.sleep(url.equals(ROOT) ? 5 : 40);
                return success(url, pages.get(url));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                return failure(url);
            } finally {
                active.decrementAndGet();
            }
        };

        CrawlReport report = new CrawlerEngine(
                config(2, 10, CrawlMode.FIXED, 3, 3),
                fetcher,
                new HtmlLinkExtractor(),
                new UrlNormalizer()
        ).crawl();

        assertEquals(CrawlStopReason.FRONTIER_EXHAUSTED, report.stopReason());
        assertEquals(6, report.pages().size());
        assertTrue(maximumActive.get() > 1);
        assertTrue(maximumActive.get() <= 3);
    }

    @Test
    void virtualThreadsRespectPerDomainConcurrency() {
        AtomicInteger active = new AtomicInteger();
        AtomicInteger maximumActive = new AtomicInteger();
        AtomicBoolean usedVirtualThread = new AtomicBoolean();
        String links = java.util.stream.IntStream.range(0, 6)
                .mapToObj(index -> "<a href='/page-" + index + "'>Page</a>")
                .collect(java.util.stream.Collectors.joining());
        PageFetcher fetcher = url -> {
            usedVirtualThread.compareAndSet(false, Thread.currentThread().isVirtual());
            int current = active.incrementAndGet();
            maximumActive.accumulateAndGet(current, Math::max);
            try {
                Thread.sleep(url.equals(ROOT) ? 5 : 50);
                return success(url, url.equals(ROOT) ? html(links) : html(""));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                return failure(url);
            } finally {
                active.decrementAndGet();
            }
        };

        CrawlReport report = new CrawlerEngine(
                config(1, 10, CrawlMode.VIRTUAL, 8, 2),
                fetcher,
                new HtmlLinkExtractor(),
                new UrlNormalizer()
        ).crawl();

        assertEquals(7, report.pages().size());
        assertTrue(usedVirtualThread.get());
        assertTrue(maximumActive.get() > 1);
        assertTrue(maximumActive.get() <= 2);
    }

    @Test
    void blocksRedirectsOutsideTheSeedHost() {
        URI outside = URI.create("https://outside.example/page");
        PageFetcher fetcher = url -> new FetchResult(
                url,
                outside,
                200,
                "text/html",
                html("<a href='/more'>More</a>"),
                FailureType.NONE,
                null,
                Duration.ofMillis(1),
                10
        );

        CrawlReport report = new CrawlerEngine(
                config(2, 10),
                fetcher,
                new HtmlLinkExtractor(),
                new UrlNormalizer()
        ).crawl();

        assertEquals(1, report.pages().size());
        assertEquals(FailureType.POLICY_BLOCKED, report.pages().getFirst().failureType());
        assertEquals(1, report.stats().failedPages());
    }

    private CrawlerConfig config(int depth, int pages) {
        return config(depth, pages, CrawlMode.SINGLE, 1);
    }

    private CrawlerConfig config(int depth, int pages, CrawlMode mode, int concurrency) {
        return config(depth, pages, mode, concurrency, 1);
    }

    private CrawlerConfig config(
            int depth,
            int pages,
            CrawlMode mode,
            int concurrency,
            int perDomainConcurrency
    ) {
        return new CrawlerConfig(
                List.of(ROOT),
                depth,
                pages,
                concurrency,
                perDomainConcurrency,
                Duration.ofSeconds(1),
                Duration.ofSeconds(10),
                Duration.ZERO,
                Duration.ZERO,
                Set.of(),
                true,
                10_000,
                0,
                "test-agent",
                mode
        );
    }

    private PageFetcher fakeFetcher(Map<URI, String> pages) {
        return url -> pages.containsKey(url) ? success(url, pages.get(url)) : failure(url);
    }

    private FetchResult success(URI url, String body) {
        return new FetchResult(
                url,
                url,
                200,
                "text/html; charset=UTF-8",
                body,
                FailureType.NONE,
                null,
                Duration.ofMillis(1),
                body.length()
        );
    }

    private FetchResult failure(URI url) {
        return new FetchResult(
                url,
                url,
                404,
                "text/html",
                null,
                FailureType.HTTP_ERROR,
                "HTTP 404",
                Duration.ofMillis(1),
                0
        );
    }

    private String html(String body) {
        return "<html><title>Page</title><body>" + body + "</body></html>";
    }
}
