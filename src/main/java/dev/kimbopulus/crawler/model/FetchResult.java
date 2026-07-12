package dev.kimbopulus.crawler.model;

import java.net.URI;
import java.time.Duration;

public record FetchResult(
        URI requestedUrl,
        URI finalUrl,
        int statusCode,
        String contentType,
        String body,
        FailureType failureType,
        String errorMessage,
        Duration duration,
        long contentSize
) {
    public boolean succeeded() {
        return failureType == FailureType.NONE;
    }

    public boolean isHtml() {
        String normalized = contentType == null ? "" : contentType.toLowerCase();
        return normalized.startsWith("text/html") || normalized.startsWith("application/xhtml+xml");
    }
}

