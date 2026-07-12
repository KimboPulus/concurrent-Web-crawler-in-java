package dev.kimbopulus.crawler.model;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

public record PageRecord(
        URI requestedUrl,
        URI finalUrl,
        int depth,
        URI parentUrl,
        int statusCode,
        String contentType,
        String title,
        List<URI> links,
        Duration fetchDuration,
        long contentSize,
        FailureType failureType,
        String failureReason,
        Instant completedAt
) {
    public PageRecord {
        links = List.copyOf(links);
    }

    public boolean succeeded() {
        return failureType == FailureType.NONE;
    }
}

