package dev.kimbopulus.crawler.engine;

import dev.kimbopulus.crawler.config.CrawlMode;
import dev.kimbopulus.crawler.config.CrawlerConfig;
import dev.kimbopulus.crawler.extract.HtmlLinkExtractor;
import dev.kimbopulus.crawler.fetch.HttpPageFetcher;
import dev.kimbopulus.crawler.fetch.PageFetcher;
import dev.kimbopulus.crawler.frontier.UrlFrontier;
import dev.kimbopulus.crawler.limit.DomainRateLimiter;
import dev.kimbopulus.crawler.model.CrawlTask;
import dev.kimbopulus.crawler.model.FailureType;
import dev.kimbopulus.crawler.model.FetchResult;
import dev.kimbopulus.crawler.model.PageRecord;
import dev.kimbopulus.crawler.progress.ProgressListener;
import dev.kimbopulus.crawler.store.CrawlResultStore;
import dev.kimbopulus.crawler.stats.CrawlStats;
import dev.kimbopulus.crawler.url.UrlNormalizer;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class CrawlerEngine {
    private static final Set<String> SKIPPED_EXTENSIONS = Set.of(
            ".7z", ".avi", ".css", ".doc", ".docx", ".gif", ".gz", ".ico",
            ".jpeg", ".jpg", ".js", ".m4a", ".mkv", ".mov", ".mp3", ".mp4",
            ".pdf", ".png", ".ppt", ".pptx", ".rar", ".svg", ".tar", ".webm",
            ".webp", ".xls", ".xlsx", ".xml", ".zip"
    );

    private final CrawlerConfig config;
    private final PageFetcher fetcher;
    private final HtmlLinkExtractor extractor;
    private final UrlNormalizer normalizer;
    private final DomainRateLimiter rateLimiter;
    private final ProgressListener progressListener;
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final Set<String> seedHosts;

    public CrawlerEngine(CrawlerConfig config) {
        this(config, ProgressListener.none());
    }

    public CrawlerEngine(CrawlerConfig config, ProgressListener progressListener) {
        this(
                config,
                new HttpPageFetcher(config),
                new HtmlLinkExtractor(),
                new UrlNormalizer(),
                progressListener
        );
    }

    public CrawlerEngine(
            CrawlerConfig config,
            PageFetcher fetcher,
            HtmlLinkExtractor extractor,
            UrlNormalizer normalizer
    ) {
        this(config, fetcher, extractor, normalizer, ProgressListener.none());
    }

    public CrawlerEngine(
            CrawlerConfig config,
            PageFetcher fetcher,
            HtmlLinkExtractor extractor,
            UrlNormalizer normalizer,
            ProgressListener progressListener
    ) {
        this.config = config;
        this.fetcher = fetcher;
        this.extractor = extractor;
        this.normalizer = normalizer;
        this.progressListener = progressListener;
        this.rateLimiter = new DomainRateLimiter(
                config.maxConcurrency(),
                config.maxConcurrencyPerDomain(),
                config.perDomainDelay()
        );
        this.seedHosts = config.seedUrls().stream()
                .map(URI::getHost)
                .map(host -> host.toLowerCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    public CrawlReport crawl() {
        return switch (config.mode()) {
            case SINGLE -> crawlSingleThreaded();
            case FIXED -> crawlWithFixedPool();
            case VIRTUAL -> crawlWithVirtualThreads();
        };
    }

    private CrawlReport crawlSingleThreaded() {
        Instant startedAt = Instant.now();
        Instant deadline = startedAt.plus(config.totalTimeout());
        CrawlStats stats = new CrawlStats();
        CrawlResultStore store = new CrawlResultStore();
        UrlFrontier frontier = createFrontier(stats);
        Instant nextProgress = nextProgressTime(startedAt);

        CrawlStopReason reason = CrawlStopReason.FRONTIER_EXHAUSTED;
        while (!frontier.isEmpty() && stats.scheduled() < config.maxPages()) {
            if (cancelled.get()) {
                reason = CrawlStopReason.CANCELLED;
                break;
            }
            if (Instant.now().isAfter(deadline)) {
                reason = CrawlStopReason.TIME_LIMIT;
                break;
            }

            CrawlTask task = frontier.poll();
            if (task == null) {
                continue;
            }

            stats.taskScheduled();
            stats.taskStarted();
            PageRecord record = crawlPage(task);
            stats.taskFinished(record);
            store.save(record);
            discoverLinks(record, frontier, stats);
            nextProgress = reportProgressIfDue(startedAt, nextProgress, stats, frontier);
        }

        if (reason == CrawlStopReason.FRONTIER_EXHAUSTED
                && stats.scheduled() >= config.maxPages()
                && !frontier.isEmpty()) {
            reason = CrawlStopReason.PAGE_LIMIT;
        }

        return finishReport(startedAt, reason, stats, store, frontier);
    }

    private CrawlReport crawlWithFixedPool() {
        ExecutorService executor = Executors.newFixedThreadPool(config.maxConcurrency());
        return runWithExecutor(executor);
    }

    private CrawlReport crawlWithVirtualThreads() {
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        return runWithExecutor(executor);
    }

    private CrawlReport runWithExecutor(ExecutorService executor) {
        try {
            return crawlConcurrently(executor);
        } finally {
            executor.shutdownNow();
            try {
                executor.awaitTermination(2, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private CrawlReport crawlConcurrently(ExecutorService executor) {
        Instant startedAt = Instant.now();
        Instant deadline = startedAt.plus(config.totalTimeout());
        CrawlStats stats = new CrawlStats();
        CrawlResultStore store = new CrawlResultStore();
        UrlFrontier frontier = createFrontier(stats);
        CompletionService<PageRecord> completion = new ExecutorCompletionService<>(executor);
        Set<Future<PageRecord>> active = new HashSet<>();
        CrawlStopReason reason = CrawlStopReason.FRONTIER_EXHAUSTED;
        Instant nextProgress = nextProgressTime(startedAt);

        while (true) {
            nextProgress = reportProgressIfDue(startedAt, nextProgress, stats, frontier);
            if (cancelled.get()) {
                reason = CrawlStopReason.CANCELLED;
                break;
            }
            if (Instant.now().isAfter(deadline)) {
                reason = CrawlStopReason.TIME_LIMIT;
                break;
            }

            while (active.size() < config.maxConcurrency()
                    && stats.scheduled() < config.maxPages()) {
                CrawlTask task = frontier.poll();
                if (task == null) {
                    break;
                }
                stats.taskScheduled();
                stats.taskStarted();
                active.add(completion.submit(() -> crawlPage(task)));
            }

            if (active.isEmpty()) {
                if (stats.scheduled() >= config.maxPages() && !frontier.isEmpty()) {
                    reason = CrawlStopReason.PAGE_LIMIT;
                }
                break;
            }

            Future<PageRecord> finished;
            try {
                finished = completion.poll(100, TimeUnit.MILLISECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                reason = CrawlStopReason.CANCELLED;
                break;
            }
            if (finished == null) {
                continue;
            }

            active.remove(finished);
            try {
                PageRecord record = finished.get();
                stats.taskFinished(record);
                store.save(record);
                discoverLinks(record, frontier, stats);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                reason = CrawlStopReason.CANCELLED;
                break;
            } catch (ExecutionException exception) {
                stats.taskAborted();
            }
        }

        active.forEach(future -> future.cancel(true));
        return finishReport(startedAt, reason, stats, store, frontier);
    }

    private Instant nextProgressTime(Instant startedAt) {
        return config.progressInterval().isZero()
                ? Instant.MAX
                : startedAt.plus(config.progressInterval());
    }

    private Instant reportProgressIfDue(
            Instant startedAt,
            Instant nextProgress,
            CrawlStats stats,
            UrlFrontier frontier
    ) {
        Instant now = Instant.now();
        if (now.isBefore(nextProgress)) {
            return nextProgress;
        }
        Duration elapsed = Duration.between(startedAt, now);
        progressListener.onProgress(stats.snapshot(elapsed, frontier.size()), elapsed);
        return now.plus(config.progressInterval());
    }

    private CrawlReport finishReport(
            Instant startedAt,
            CrawlStopReason reason,
            CrawlStats stats,
            CrawlResultStore store,
            UrlFrontier frontier
    ) {
        Duration duration = Duration.between(startedAt, Instant.now());
        return new CrawlReport(
                reason,
                duration,
                stats.snapshot(duration, frontier.size()),
                store.records()
        );
    }

    public void cancel() {
        cancelled.set(true);
    }

    private PageRecord crawlPage(CrawlTask task) {
        FetchResult fetch;
        try (DomainRateLimiter.Permit ignored = rateLimiter.acquire(task.url())) {
            fetch = fetcher.fetch(task.url());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            fetch = new FetchResult(
                    task.url(),
                    task.url(),
                    0,
                    null,
                    null,
                    FailureType.INTERRUPTED,
                    "Fetch was interrupted while waiting for a permit",
                    Duration.ZERO,
                    0
            );
        }
        String title = "";
        java.util.List<URI> links = java.util.List.of();
        URI finalUrl = fetch.finalUrl();

        if (fetch.succeeded() && !isAllowed(finalUrl)) {
            return new PageRecord(
                    task.url(),
                    finalUrl,
                    task.depth(),
                    task.parentUrl(),
                    fetch.statusCode(),
                    fetch.contentType(),
                    "",
                    java.util.List.of(),
                    fetch.duration(),
                    fetch.contentSize(),
                    FailureType.POLICY_BLOCKED,
                    "Redirect target is blocked by crawl policy",
                    Instant.now()
            );
        }

        if (fetch.succeeded() && fetch.isHtml() && fetch.body() != null) {
            try {
                HtmlLinkExtractor.ExtractionResult extraction = extractor.extract(
                        finalUrl,
                        fetch.body()
                );
                title = extraction.title();
                links = extraction.links().stream()
                        .map(link -> normalizer.normalize(finalUrl, link))
                        .flatMap(java.util.Optional::stream)
                        .toList();
            } catch (RuntimeException exception) {
                return new PageRecord(
                        task.url(),
                        finalUrl,
                        task.depth(),
                        task.parentUrl(),
                        fetch.statusCode(),
                        fetch.contentType(),
                        "",
                        java.util.List.of(),
                        fetch.duration(),
                        fetch.contentSize(),
                        FailureType.UNKNOWN,
                        "HTML parsing failed: " + exception.getMessage(),
                        Instant.now()
                );
            }
        }

        return new PageRecord(
                task.url(),
                finalUrl,
                task.depth(),
                task.parentUrl(),
                fetch.statusCode(),
                fetch.contentType(),
                title,
                links,
                fetch.duration(),
                fetch.contentSize(),
                fetch.failureType(),
                fetch.errorMessage(),
                Instant.now()
        );
    }

    private UrlFrontier createFrontier(CrawlStats stats) {
        UrlFrontier frontier = new UrlFrontier(config.maxPages());
        for (URI seed : config.seedUrls()) {
            normalizer.normalize(seed).ifPresent(url -> addToFrontier(
                    frontier,
                    stats,
                    url,
                    0,
                    null
            ));
        }
        return frontier;
    }

    private void discoverLinks(
            PageRecord record,
            UrlFrontier frontier,
            CrawlStats stats
    ) {
        if (!record.succeeded()
                || record.links() == null
                || record.depth() >= config.maxDepth()) {
            return;
        }

        for (URI link : record.links()) {
            if (isAllowed(link)) {
                addToFrontier(frontier, stats, link, record.depth() + 1, record.finalUrl());
            } else {
                stats.urlSkippedByPolicy();
            }
        }
    }

    private void addToFrontier(
            UrlFrontier frontier,
            CrawlStats stats,
            URI url,
            int depth,
            URI parentUrl
    ) {
        UrlFrontier.OfferResult result = frontier.offer(url, depth, parentUrl);
        switch (result) {
            case ADDED -> stats.urlDiscovered();
            case DUPLICATE -> stats.duplicateIgnored();
            case FULL -> stats.urlSkippedByPolicy();
        }
    }

    private boolean isAllowed(URI url) {
        String host = url.getHost();
        if (host == null) {
            return false;
        }
        String normalizedHost = host.toLowerCase(Locale.ROOT);
        if (config.sameHostOnly() && !seedHosts.contains(normalizedHost)) {
            return false;
        }
        if (!config.allowedDomains().isEmpty()
                && config.allowedDomains().stream().noneMatch(domain ->
                normalizedHost.equals(domain) || normalizedHost.endsWith("." + domain))) {
            return false;
        }

        String path = url.getPath().toLowerCase(Locale.ROOT);
        return SKIPPED_EXTENSIONS.stream().noneMatch(path::endsWith);
    }
}
