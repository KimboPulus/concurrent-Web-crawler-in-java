# Concurrent Web Crawler

A small Java 21 project for learning controlled concurrency with real HTTP requests.

It starts from one or more URLs, follows HTML links, avoids duplicate work, and stops at a page, depth, or time limit.

## Features

- single-threaded, fixed-pool, and virtual-thread modes
- breadth-first URL frontier
- URL normalization and duplicate prevention
- global and per-domain concurrency limits
- delay between requests to one host
- request, response-size, page, depth, and total-time limits
- bounded exponential retries for timeouts, network errors, `429`, and temporary `5xx` responses
- same-host and allowed-domain rules
- progress and final statistics
- JSON, CSV, and Graphviz DOT exports

## Requirements

- Java 21 or newer

## Build

Windows:

```powershell
.\mvnw.cmd clean package
```

Linux or macOS:

```bash
./mvnw clean package
```

## Run

```powershell
java -jar target/concurrent-web-crawler-1.0.0-SNAPSHOT.jar https://example.com
```

Example with limits:

```powershell
java -jar target/concurrent-web-crawler-1.0.0-SNAPSHOT.jar https://example.com `
  --depth 2 `
  --pages 100 `
  --mode virtual `
  --concurrency 32 `
  --per-domain 3 `
  --delay-ms 250
```

Available modes:

- `single` uses one thread
- `fixed` uses a fixed platform-thread pool
- `virtual` uses one virtual thread per active fetch

Run with `--help` to see every option.

## Results

The default `crawl-output` directory contains:

- `crawl-results.json`
- `crawl-results.csv`
- `crawl-graph.dot`

Graphviz can turn the DOT file into an image:

```powershell
dot -Tpng crawl-output/crawl-graph.dot -o crawl-output/crawl-graph.png
```

## Test

```powershell
.\mvnw.cmd test
```

Tests use a local HTTP server. They cover cycles, duplicate links, redirects, timeouts, HTTP errors, large responses, non-HTML resources, depth limits, page limits, and concurrency limits.

See [design notes](docs/design-notes.md) for executor tradeoffs, scheduler shape,
and deliberately unsupported behavior. CI runs the complete suite and smoke-tests
the shaded command-line JAR on Java 21.

## Main Classes

- `CrawlerApp` starts the command-line program
- `CrawlerEngine` coordinates scheduling and stopping
- `UrlFrontier` stores pending and seen URLs
- `HttpPageFetcher` performs bounded HTTP requests
- `HtmlLinkExtractor` parses links with jsoup
- `DomainRateLimiter` controls global and host traffic
- `CrawlStats` stores thread-safe counters
- `ResultExporter` writes result files

## Current Limits

The crawler does not execute JavaScript, log in, store cookies, read `robots.txt`, or persist crawls in a database. Use conservative limits and crawl only sites you are allowed to access.
