package dev.kimbopulus.crawler.fetch;

import dev.kimbopulus.crawler.config.CrawlerConfig;
import dev.kimbopulus.crawler.model.FailureType;
import dev.kimbopulus.crawler.model.FetchResult;

import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class HttpPageFetcher implements PageFetcher {
    private static final Pattern CHARSET_PATTERN = Pattern.compile(
            "charset\\s*=\\s*[\"']?([^;\"'\\s]+)",
            Pattern.CASE_INSENSITIVE
    );

    private final CrawlerConfig config;
    private final HttpClient client;

    public HttpPageFetcher(CrawlerConfig config) {
        this.config = config;
        this.client = HttpClient.newBuilder()
                .connectTimeout(config.requestTimeout())
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public FetchResult fetch(URI url) {
        Instant startedAt = Instant.now();
        FetchResult result = null;

        for (int attempt = 0; attempt <= config.maxRetries(); attempt++) {
            result = fetchOnce(url);
            if (!shouldRetry(result) || attempt == config.maxRetries()) {
                return withDuration(result, Duration.between(startedAt, Instant.now()));
            }

            try {
                Thread.sleep(retryDelay(attempt));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                return failed(url, url, 0, null, FailureType.INTERRUPTED,
                        "Fetch was interrupted during retry backoff", startedAt, 0);
            }
        }

        return withDuration(result, Duration.between(startedAt, Instant.now()));
    }

    private FetchResult fetchOnce(URI url) {
        Instant startedAt = Instant.now();
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(url)
                    .timeout(config.requestTimeout())
                    .header("User-Agent", config.userAgent())
                    .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.5")
                    .GET()
                    .build();
        } catch (IllegalArgumentException exception) {
            return failed(url, url, 0, null, FailureType.INVALID_URL,
                    exception.getMessage(), startedAt, 0);
        }

        try {
            HttpResponse<InputStream> response = client.send(
                    request,
                    HttpResponse.BodyHandlers.ofInputStream()
            );
            String contentType = response.headers()
                    .firstValue("Content-Type")
                    .orElse("");
            long declaredLength = response.headers()
                    .firstValueAsLong("Content-Length")
                    .orElse(-1);

            try (InputStream input = response.body()) {
                if (declaredLength > config.maxResponseBytes()) {
                    return failed(url, response.uri(), response.statusCode(), contentType,
                            FailureType.TOO_LARGE, "Content-Length exceeds the configured limit",
                            startedAt, declaredLength);
                }

                byte[] bytes = input.readNBytes((int) Math.min(
                        Integer.MAX_VALUE,
                        config.maxResponseBytes() + 1
                ));
                if (bytes.length > config.maxResponseBytes()) {
                    return failed(url, response.uri(), response.statusCode(), contentType,
                            FailureType.TOO_LARGE, "Response body exceeds the configured limit",
                            startedAt, bytes.length);
                }

                String body = isTextContent(contentType)
                        ? new String(bytes, detectCharset(contentType))
                        : null;
                FailureType failure = response.statusCode() >= 400
                        ? FailureType.HTTP_ERROR
                        : FailureType.NONE;
                String message = failure == FailureType.NONE
                        ? null
                        : "HTTP " + response.statusCode();

                return new FetchResult(
                        url,
                        response.uri(),
                        response.statusCode(),
                        contentType,
                        body,
                        failure,
                        message,
                        Duration.between(startedAt, Instant.now()),
                        bytes.length
                );
            }
        } catch (HttpTimeoutException exception) {
            return failed(url, url, 0, null, FailureType.TIMEOUT,
                    exception.getMessage(), startedAt, 0);
        } catch (UnknownHostException exception) {
            return failed(url, url, 0, null, FailureType.DNS,
                    exception.getMessage(), startedAt, 0);
        } catch (ConnectException exception) {
            return failed(url, url, 0, null, FailureType.CONNECTION,
                    exception.getMessage(), startedAt, 0);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return failed(url, url, 0, null, FailureType.INTERRUPTED,
                    "Fetch was interrupted", startedAt, 0);
        } catch (IOException exception) {
            FailureType type = rootCause(exception) instanceof UnknownHostException
                    ? FailureType.DNS
                    : FailureType.IO_ERROR;
            return failed(url, url, 0, null, type,
                    exception.getMessage(), startedAt, 0);
        } catch (RuntimeException exception) {
            return failed(url, url, 0, null, FailureType.UNKNOWN,
                    exception.getMessage(), startedAt, 0);
        }
    }

    private boolean shouldRetry(FetchResult result) {
        if (result.statusCode() == 429 || result.statusCode() == 500
                || result.statusCode() == 502 || result.statusCode() == 503
                || result.statusCode() == 504) {
            return true;
        }
        return result.failureType() == FailureType.TIMEOUT
                || result.failureType() == FailureType.CONNECTION
                || result.failureType() == FailureType.DNS
                || result.failureType() == FailureType.IO_ERROR;
    }

    private long retryDelay(int attempt) {
        long delay = 250L << Math.min(attempt, 4);
        return Math.min(delay, 4_000L);
    }

    private FetchResult withDuration(FetchResult result, Duration duration) {
        return new FetchResult(
                result.requestedUrl(),
                result.finalUrl(),
                result.statusCode(),
                result.contentType(),
                result.body(),
                result.failureType(),
                result.errorMessage(),
                duration,
                result.contentSize()
        );
    }

    private FetchResult failed(
            URI requestedUrl,
            URI finalUrl,
            int statusCode,
            String contentType,
            FailureType type,
            String message,
            Instant startedAt,
            long contentSize
    ) {
        return new FetchResult(
                requestedUrl,
                finalUrl,
                statusCode,
                contentType,
                null,
                type,
                message,
                Duration.between(startedAt, Instant.now()),
                contentSize
        );
    }

    private boolean isTextContent(String contentType) {
        String normalized = contentType.toLowerCase(Locale.ROOT);
        return normalized.startsWith("text/")
                || normalized.startsWith("application/xhtml+xml")
                || normalized.startsWith("application/json")
                || normalized.isBlank();
    }

    private Charset detectCharset(String contentType) {
        Matcher matcher = CHARSET_PATTERN.matcher(contentType);
        if (matcher.find()) {
            try {
                return Charset.forName(matcher.group(1));
            } catch (RuntimeException ignored) {
                return StandardCharsets.UTF_8;
            }
        }
        return StandardCharsets.UTF_8;
    }

    private Throwable rootCause(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }
}

