package dev.kimbopulus.crawler.cli;

import dev.kimbopulus.crawler.config.CrawlMode;
import dev.kimbopulus.crawler.config.CrawlerConfig;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public record CliOptions(CrawlerConfig config, Path outputDirectory) {
    public static CliOptions parse(String[] args) {
        List<URI> seeds = new ArrayList<>();
        Set<String> allowedDomains = new HashSet<>();
        int depth = 2;
        int pages = 100;
        int concurrency = 32;
        int perDomain = 3;
        long requestTimeoutSeconds = 10;
        long totalTimeoutSeconds = 120;
        long delayMillis = 250;
        long progressSeconds = 2;
        long maxBytes = 2_000_000;
        int retries = 2;
        boolean sameHost = true;
        String userAgent = "ConcurrentWebCrawler/1.0";
        CrawlMode mode = CrawlMode.VIRTUAL;
        Path output = Path.of("crawl-output");

        for (int index = 0; index < args.length; index++) {
            String argument = args[index];
            if (!argument.startsWith("--")) {
                seeds.add(parseUri(argument));
                continue;
            }

            switch (argument) {
                case "--seed" -> seeds.add(parseUri(nextValue(args, ++index, argument)));
                case "--allow-domain" -> allowedDomains.add(nextValue(args, ++index, argument));
                case "--depth" -> depth = positiveOrZero(nextValue(args, ++index, argument), argument);
                case "--pages" -> pages = positive(nextValue(args, ++index, argument), argument);
                case "--concurrency" ->
                        concurrency = positive(nextValue(args, ++index, argument), argument);
                case "--per-domain" ->
                        perDomain = positive(nextValue(args, ++index, argument), argument);
                case "--request-timeout" ->
                        requestTimeoutSeconds = positiveLong(nextValue(args, ++index, argument), argument);
                case "--total-timeout" ->
                        totalTimeoutSeconds = positiveLong(nextValue(args, ++index, argument), argument);
                case "--delay-ms" ->
                        delayMillis = positiveOrZeroLong(nextValue(args, ++index, argument), argument);
                case "--progress-seconds" ->
                        progressSeconds = positiveOrZeroLong(nextValue(args, ++index, argument), argument);
                case "--max-bytes" ->
                        maxBytes = positiveLong(nextValue(args, ++index, argument), argument);
                case "--retries" ->
                        retries = positiveOrZero(nextValue(args, ++index, argument), argument);
                case "--same-host" ->
                        sameHost = parseBoolean(nextValue(args, ++index, argument), argument);
                case "--user-agent" -> userAgent = nextValue(args, ++index, argument);
                case "--mode" -> mode = CrawlMode.from(nextValue(args, ++index, argument));
                case "--output" -> output = Path.of(nextValue(args, ++index, argument));
                default -> throw new IllegalArgumentException("Unknown option: " + argument);
            }
        }

        if (seeds.isEmpty()) {
            throw new IllegalArgumentException("At least one seed URL is required");
        }

        CrawlerConfig config = new CrawlerConfig(
                seeds,
                depth,
                pages,
                concurrency,
                perDomain,
                Duration.ofSeconds(requestTimeoutSeconds),
                Duration.ofSeconds(totalTimeoutSeconds),
                Duration.ofMillis(delayMillis),
                Duration.ofSeconds(progressSeconds),
                allowedDomains,
                sameHost,
                maxBytes,
                retries,
                userAgent,
                mode
        );
        return new CliOptions(config, output);
    }

    public static String usage() {
        return """
                Usage:
                  java -jar target/concurrent-web-crawler-1.0.0-SNAPSHOT.jar <seed-url> [options]

                Options:
                  --seed <url>               Add another seed URL
                  --depth <n>                Maximum link depth (default: 2)
                  --pages <n>                Maximum pages to fetch (default: 100)
                  --mode <single|fixed|virtual>
                  --concurrency <n>          Global fetch limit (default: 32)
                  --per-domain <n>           Fetch limit per host (default: 3)
                  --delay-ms <n>             Delay between starts on one host (default: 250)
                  --request-timeout <sec>    Timeout for one request (default: 10)
                  --total-timeout <sec>      Timeout for the whole crawl (default: 120)
                  --max-bytes <n>            Maximum response body size (default: 2000000)
                  --retries <n>              Retries for temporary failures, 0-10 (default: 2)
                  --same-host <true|false>   Stay on seed hosts (default: true)
                  --allow-domain <domain>    Allow a domain and its subdomains
                  --progress-seconds <sec>   Progress interval, 0 disables it (default: 2)
                  --output <directory>       Result directory (default: crawl-output)
                  --user-agent <value>       HTTP User-Agent value
                  --help                     Show this help
                """;
    }

    private static URI parseUri(String value) {
        try {
            URI uri = URI.create(value);
            if (uri.getScheme() == null || uri.getHost() == null) {
                throw new IllegalArgumentException();
            }
            return uri;
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Invalid seed URL: " + value);
        }
    }

    private static String nextValue(String[] args, int index, String option) {
        if (index >= args.length) {
            throw new IllegalArgumentException("Missing value for " + option);
        }
        return args[index];
    }

    private static int positive(String value, String option) {
        int parsed = parseInt(value, option);
        if (parsed < 1) {
            throw new IllegalArgumentException(option + " must be positive");
        }
        return parsed;
    }

    private static int positiveOrZero(String value, String option) {
        int parsed = parseInt(value, option);
        if (parsed < 0) {
            throw new IllegalArgumentException(option + " cannot be negative");
        }
        return parsed;
    }

    private static int parseInt(String value, String option) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid number for " + option + ": " + value);
        }
    }

    private static long positiveLong(String value, String option) {
        long parsed = positiveOrZeroLong(value, option);
        if (parsed == 0) {
            throw new IllegalArgumentException(option + " must be positive");
        }
        return parsed;
    }

    private static long positiveOrZeroLong(String value, String option) {
        try {
            long parsed = Long.parseLong(value);
            if (parsed < 0) {
                throw new IllegalArgumentException(option + " cannot be negative");
            }
            return parsed;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid number for " + option + ": " + value);
        }
    }

    private static boolean parseBoolean(String value, String option) {
        if (value.equalsIgnoreCase("true")) {
            return true;
        }
        if (value.equalsIgnoreCase("false")) {
            return false;
        }
        throw new IllegalArgumentException(option + " must be true or false");
    }
}
