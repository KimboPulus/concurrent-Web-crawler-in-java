package dev.kimbopulus.crawler.frontier;

import dev.kimbopulus.crawler.model.CrawlTask;

import java.net.URI;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;

public final class UrlFrontier {
    private final LinkedBlockingQueue<CrawlTask> queue;
    private final Set<URI> seen = ConcurrentHashMap.newKeySet();
    private final AtomicLong nextTaskId = new AtomicLong(1);

    public UrlFrontier(int capacity) {
        queue = new LinkedBlockingQueue<>(capacity);
    }

    public OfferResult offer(URI url, int depth, URI parentUrl) {
        if (!seen.add(url)) {
            return OfferResult.DUPLICATE;
        }

        CrawlTask task = new CrawlTask(
                nextTaskId.getAndIncrement(),
                url,
                depth,
                parentUrl,
                Instant.now()
        );
        if (!queue.offer(task)) {
            seen.remove(url);
            return OfferResult.FULL;
        }
        return OfferResult.ADDED;
    }

    public CrawlTask poll() {
        return queue.poll();
    }

    public int size() {
        return queue.size();
    }

    public boolean isEmpty() {
        return queue.isEmpty();
    }

    public enum OfferResult {
        ADDED,
        DUPLICATE,
        FULL
    }
}

