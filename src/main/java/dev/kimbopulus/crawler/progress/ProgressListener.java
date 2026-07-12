package dev.kimbopulus.crawler.progress;

import dev.kimbopulus.crawler.stats.CrawlStatsSnapshot;

import java.time.Duration;

@FunctionalInterface
public interface ProgressListener {
    void onProgress(CrawlStatsSnapshot stats, Duration elapsed);

    static ProgressListener none() {
        return (stats, elapsed) -> {
        };
    }
}

