package dev.kimbopulus.crawler.progress;

import dev.kimbopulus.crawler.stats.CrawlStatsSnapshot;

import java.io.PrintStream;
import java.time.Duration;

public final class ConsoleProgressListener implements ProgressListener {
    private final PrintStream out;

    public ConsoleProgressListener(PrintStream out) {
        this.out = out;
    }

    @Override
    public void onProgress(CrawlStatsSnapshot stats, Duration elapsed) {
        out.printf(
                "[progress] completed=%d failed=%d active=%d frontier=%d rate=%.2f pages/s elapsed=%.1fs%n",
                stats.completedFetches(),
                stats.failedPages(),
                stats.activeTasks(),
                stats.frontierSize(),
                stats.pagesPerSecond(),
                elapsed.toMillis() / 1_000.0
        );
    }
}

