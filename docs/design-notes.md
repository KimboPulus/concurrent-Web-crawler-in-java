# Design notes

## Why three execution modes

`single` is a deterministic baseline. `fixed` caps platform threads. `virtual`
uses `Executors.newVirtualThreadPerTaskExecutor()` but still obeys configured
global and per-host limits. Virtual threads remove thread-pool sizing pressure;
they do not make unlimited requests safe.

Concurrent modes share one scheduling loop and an `ExecutorCompletionService`.
Only completed pages add new links to the breadth-first frontier. This keeps
deduplication and page-limit decisions in one place instead of spreading them
across worker threads.

## Rate-limit tradeoff

`DomainRateLimiter` uses fair semaphores for global and host permits, plus a
minimum delay between requests to one host. Fairness costs some throughput but
prevents one fast host from occupying every permit during a multi-domain crawl.

## Deliberate non-features

- No JavaScript execution: this is an HTTP/HTML crawler, not a browser.
- No authentication or cookie jar: avoids accidental account-scoped crawling.
- No `robots.txt` parser yet: callers must use conservative limits and obtain
  permission. This gap prevents describing the tool as production-ready.
- No persistent frontier: interrupted crawls start again.

Tests use local HTTP servers so redirect, timeout, cycle, limit, and concurrency
behavior stays reproducible without crawling third-party sites.
