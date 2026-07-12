package dev.kimbopulus.crawler.engine;

import dev.kimbopulus.crawler.model.PageRecord;
import dev.kimbopulus.crawler.stats.CrawlStatsSnapshot;

import java.time.Duration;
import java.util.List;

public record CrawlReport(
        CrawlStopReason stopReason,
        Duration duration,
        CrawlStatsSnapshot stats,
        List<PageRecord> pages
) {
    public CrawlReport {
        pages = List.copyOf(pages);
    }
}

