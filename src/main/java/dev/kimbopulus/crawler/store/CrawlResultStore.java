package dev.kimbopulus.crawler.store;

import dev.kimbopulus.crawler.model.PageRecord;

import java.net.URI;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public final class CrawlResultStore {
    private final ConcurrentHashMap<URI, PageRecord> records = new ConcurrentHashMap<>();

    public void save(PageRecord record) {
        records.put(record.requestedUrl(), record);
    }

    public List<PageRecord> records() {
        return records.values().stream()
                .sorted(Comparator.comparing(record -> record.requestedUrl().toString()))
                .toList();
    }
}

