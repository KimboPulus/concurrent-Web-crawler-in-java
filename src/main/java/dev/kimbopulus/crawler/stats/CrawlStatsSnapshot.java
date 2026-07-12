package dev.kimbopulus.crawler.stats;

import dev.kimbopulus.crawler.model.FailureType;

import java.time.Duration;
import java.util.Map;

public record CrawlStatsSnapshot(
        long discoveredUrls,
        long scheduledUrls,
        long completedFetches,
        long successfulHtmlPages,
        long failedPages,
        long skippedNonHtmlResources,
        long skippedByPolicy,
        long duplicateUrls,
        int activeTasks,
        int frontierSize,
        Duration averageFetchTime,
        Duration maximumFetchTime,
        double pagesPerSecond,
        Map<Integer, Long> statusCodes,
        Map<FailureType, Long> errorsByType,
        Map<String, Long> pagesByDomain
) {
    public CrawlStatsSnapshot {
        statusCodes = Map.copyOf(statusCodes);
        errorsByType = Map.copyOf(errorsByType);
        pagesByDomain = Map.copyOf(pagesByDomain);
    }
}

