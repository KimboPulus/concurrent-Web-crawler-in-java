package dev.kimbopulus.crawler.fetch;

import dev.kimbopulus.crawler.model.FetchResult;

import java.net.URI;

@FunctionalInterface
public interface PageFetcher {
    FetchResult fetch(URI url);
}

