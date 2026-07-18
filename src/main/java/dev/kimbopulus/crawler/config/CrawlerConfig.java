package dev.kimbopulus.crawler.config;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

public record CrawlerConfig(
        List<URI> seedUrls,
        int maxDepth,
        int maxPages,
        int maxConcurrency,
        int maxConcurrencyPerDomain,
        Duration requestTimeout,
        Duration totalTimeout,
        Duration perDomainDelay,
        Duration progressInterval,
        Set<String> allowedDomains,
        boolean sameHostOnly,
        long maxResponseBytes,
        int maxRetries,
        String userAgent,
        CrawlMode mode
) {
    public CrawlerConfig {
        seedUrls = List.copyOf(seedUrls);
        allowedDomains = allowedDomains.stream()
                .map(domain -> domain.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());

        if (seedUrls.isEmpty()) {
            throw new IllegalArgumentException("At least one seed URL is required");
        }
        if (seedUrls.stream().anyMatch(uri -> uri.getHost() == null)) {
            throw new IllegalArgumentException("Every seed URL must have a host");
        }
        if (maxDepth < 0) {
            throw new IllegalArgumentException("Max depth cannot be negative");
        }
        if (maxPages < 1) {
            throw new IllegalArgumentException("Max pages must be positive");
        }
        if (maxConcurrency < 1 || maxConcurrencyPerDomain < 1) {
            throw new IllegalArgumentException("Concurrency limits must be positive");
        }
        if (maxConcurrencyPerDomain > maxConcurrency) {
            throw new IllegalArgumentException("Per-domain concurrency cannot exceed global concurrency");
        }
        if (requestTimeout.isZero() || requestTimeout.isNegative()) {
            throw new IllegalArgumentException("Request timeout must be positive");
        }
        if (totalTimeout.isZero() || totalTimeout.isNegative()) {
            throw new IllegalArgumentException("Total timeout must be positive");
        }
        if (perDomainDelay.isNegative() || progressInterval.isNegative()) {
            throw new IllegalArgumentException("Intervals cannot be negative");
        }
        if (maxResponseBytes < 1 || maxResponseBytes >= Integer.MAX_VALUE) {
            throw new IllegalArgumentException(
                    "Max response size must be between 1 and " + (Integer.MAX_VALUE - 1)
            );
        }
        if (maxRetries < 0 || maxRetries > 10) {
            throw new IllegalArgumentException("Max retries must be between 0 and 10");
        }
        if (userAgent == null || userAgent.isBlank()) {
            throw new IllegalArgumentException("User agent cannot be blank");
        }
    }

    public static CrawlerConfig defaults(URI seedUrl) {
        return new CrawlerConfig(
                List.of(seedUrl),
                2,
                100,
                32,
                3,
                Duration.ofSeconds(10),
                Duration.ofMinutes(2),
                Duration.ofMillis(250),
                Duration.ofSeconds(2),
                Set.of(),
                true,
                2_000_000,
                2,
                "ConcurrentWebCrawler/1.0 (+https://github.com/KimboPulus/concurrent-Web-crawler-in-java)",
                CrawlMode.VIRTUAL
        );
    }
}
