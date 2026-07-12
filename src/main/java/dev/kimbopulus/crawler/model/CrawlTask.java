package dev.kimbopulus.crawler.model;

import java.net.URI;
import java.time.Instant;

public record CrawlTask(
        long id,
        URI url,
        int depth,
        URI parentUrl,
        Instant discoveredAt
) {
}

