package dev.kimbopulus.crawler.limit;

import java.net.URI;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class DomainRateLimiter {
    private final Semaphore globalPermits;
    private final int permitsPerDomain;
    private final long delayNanos;
    private final ConcurrentHashMap<String, HostState> hosts = new ConcurrentHashMap<>();

    public DomainRateLimiter(
            int globalConcurrency,
            int concurrencyPerDomain,
            Duration perDomainDelay
    ) {
        globalPermits = new Semaphore(globalConcurrency, true);
        permitsPerDomain = concurrencyPerDomain;
        delayNanos = perDomainDelay.toNanos();
    }

    public Permit acquire(URI url) throws InterruptedException {
        String host = url.getHost();
        if (host == null) {
            throw new IllegalArgumentException("URL has no host: " + url);
        }

        HostState state = hosts.computeIfAbsent(
                host.toLowerCase(Locale.ROOT),
                ignored -> new HostState(permitsPerDomain)
        );
        globalPermits.acquire();
        boolean hostAcquired = false;
        try {
            state.permits.acquire();
            hostAcquired = true;
            waitForTurn(state);
            return new Permit(globalPermits, state.permits);
        } catch (InterruptedException | RuntimeException exception) {
            if (hostAcquired) {
                state.permits.release();
            }
            globalPermits.release();
            throw exception;
        }
    }

    private void waitForTurn(HostState state) throws InterruptedException {
        if (delayNanos == 0) {
            return;
        }

        synchronized (state) {
            long waitNanos = state.nextStartNanos - System.nanoTime();
            if (waitNanos > 0) {
                TimeUnit.NANOSECONDS.sleep(waitNanos);
            }
            state.nextStartNanos = System.nanoTime() + delayNanos;
        }
    }

    private static final class HostState {
        private final Semaphore permits;
        private long nextStartNanos;

        private HostState(int permitCount) {
            permits = new Semaphore(permitCount, true);
        }
    }

    public static final class Permit implements AutoCloseable {
        private final Semaphore global;
        private final Semaphore host;
        private final AtomicBoolean closed = new AtomicBoolean();

        private Permit(Semaphore global, Semaphore host) {
            this.global = global;
            this.host = host;
        }

        @Override
        public void close() {
            if (closed.compareAndSet(false, true)) {
                host.release();
                global.release();
            }
        }
    }
}
