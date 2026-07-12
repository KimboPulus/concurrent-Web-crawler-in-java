package dev.kimbopulus.crawler.stats;

import dev.kimbopulus.crawler.model.FailureType;
import dev.kimbopulus.crawler.model.PageRecord;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import java.util.stream.Collectors;

public final class CrawlStats {
    private final LongAdder discovered = new LongAdder();
    private final LongAdder scheduled = new LongAdder();
    private final LongAdder completed = new LongAdder();
    private final LongAdder successfulHtml = new LongAdder();
    private final LongAdder failed = new LongAdder();
    private final LongAdder skippedNonHtml = new LongAdder();
    private final LongAdder skippedByPolicy = new LongAdder();
    private final LongAdder duplicates = new LongAdder();
    private final LongAdder totalFetchNanos = new LongAdder();
    private final AtomicLong maxFetchNanos = new AtomicLong();
    private final AtomicInteger activeTasks = new AtomicInteger();
    private final ConcurrentHashMap<Integer, LongAdder> statusCodes = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<FailureType, LongAdder> errors = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, LongAdder> pagesByDomain = new ConcurrentHashMap<>();

    public void urlDiscovered() {
        discovered.increment();
    }

    public void duplicateIgnored() {
        duplicates.increment();
    }

    public void urlSkippedByPolicy() {
        skippedByPolicy.increment();
    }

    public void taskScheduled() {
        scheduled.increment();
    }

    public void taskStarted() {
        activeTasks.incrementAndGet();
    }

    public void taskFinished(PageRecord record) {
        activeTasks.decrementAndGet();
        completed.increment();
        long fetchNanos = record.fetchDuration().toNanos();
        totalFetchNanos.add(fetchNanos);
        maxFetchNanos.accumulateAndGet(fetchNanos, Math::max);

        if (record.statusCode() > 0) {
            statusCodes.computeIfAbsent(record.statusCode(), ignored -> new LongAdder()).increment();
        }
        if (record.requestedUrl().getHost() != null) {
            pagesByDomain.computeIfAbsent(
                    record.requestedUrl().getHost(),
                    ignored -> new LongAdder()
            ).increment();
        }

        if (!record.succeeded()) {
            failed.increment();
            errors.computeIfAbsent(record.failureType(), ignored -> new LongAdder()).increment();
        } else if (isHtml(record.contentType())) {
            successfulHtml.increment();
        } else {
            skippedNonHtml.increment();
        }
    }

    public void taskAborted() {
        activeTasks.decrementAndGet();
        failed.increment();
        errors.computeIfAbsent(FailureType.UNKNOWN, ignored -> new LongAdder()).increment();
    }

    public long scheduled() {
        return scheduled.sum();
    }

    public CrawlStatsSnapshot snapshot(Duration crawlDuration, int frontierSize) {
        long completedCount = completed.sum();
        Duration averageFetchTime = completedCount == 0
                ? Duration.ZERO
                : Duration.ofNanos(totalFetchNanos.sum() / completedCount);
        double seconds = Math.max(crawlDuration.toNanos() / 1_000_000_000.0, 0.001);

        return new CrawlStatsSnapshot(
                discovered.sum(),
                scheduled.sum(),
                completedCount,
                successfulHtml.sum(),
                failed.sum(),
                skippedNonHtml.sum(),
                skippedByPolicy.sum(),
                duplicates.sum(),
                activeTasks.get(),
                frontierSize,
                averageFetchTime,
                Duration.ofNanos(maxFetchNanos.get()),
                completedCount / seconds,
                toLongMap(statusCodes),
                toLongMap(errors),
                toLongMap(pagesByDomain)
        );
    }

    private boolean isHtml(String contentType) {
        if (contentType == null) {
            return false;
        }
        String normalized = contentType.toLowerCase(Locale.ROOT);
        return normalized.startsWith("text/html")
                || normalized.startsWith("application/xhtml+xml");
    }

    private <K> Map<K, Long> toLongMap(ConcurrentHashMap<K, LongAdder> source) {
        return source.entrySet().stream()
                .collect(Collectors.toUnmodifiableMap(
                        Map.Entry::getKey,
                        entry -> entry.getValue().sum()
                ));
    }
}
