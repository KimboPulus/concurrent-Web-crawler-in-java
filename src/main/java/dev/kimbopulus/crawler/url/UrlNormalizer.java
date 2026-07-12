package dev.kimbopulus.crawler.url;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

public final class UrlNormalizer {
    private static final Set<String> TRACKING_PARAMETERS = Set.of(
            "fbclid",
            "gclid",
            "utm_campaign",
            "utm_content",
            "utm_medium",
            "utm_source",
            "utm_term"
    );

    public Optional<URI> normalize(URI baseUrl, String rawLink) {
        if (rawLink == null || rawLink.isBlank()) {
            return Optional.empty();
        }

        try {
            return normalize(baseUrl.resolve(rawLink.trim()));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    public Optional<URI> normalize(URI input) {
        if (input == null || input.getScheme() == null) {
            return Optional.empty();
        }

        String scheme = input.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            return Optional.empty();
        }

        String host = input.getHost();
        if (host == null || input.getUserInfo() != null) {
            return Optional.empty();
        }
        host = host.toLowerCase(Locale.ROOT);

        int port = input.getPort();
        if ((scheme.equals("http") && port == 80) || (scheme.equals("https") && port == 443)) {
            port = -1;
        }

        String path = input.normalize().getRawPath();
        if (path == null || path.isBlank()) {
            path = "/";
        } else if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }

        String query = removeTrackingParameters(input.getRawQuery());

        try {
            String authorityHost = host.contains(":") ? "[" + host + "]" : host;
            String authority = port < 0 ? authorityHost : authorityHost + ":" + port;
            StringBuilder value = new StringBuilder()
                    .append(scheme)
                    .append("://")
                    .append(authority)
                    .append(path);
            if (query != null && !query.isBlank()) {
                value.append('?').append(query);
            }
            return Optional.of(new URI(value.toString()));
        } catch (URISyntaxException exception) {
            return Optional.empty();
        }
    }

    private String removeTrackingParameters(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return null;
        }

        String filtered = rawQuery.lines()
                .flatMap(line -> java.util.Arrays.stream(line.split("&")))
                .filter(parameter -> {
                    String rawName = parameter.split("=", 2)[0];
                    String name = URLDecoder.decode(rawName, StandardCharsets.UTF_8)
                            .toLowerCase(Locale.ROOT);
                    return !TRACKING_PARAMETERS.contains(name);
                })
                .reduce((left, right) -> left + "&" + right)
                .orElse("");
        return filtered.isBlank() ? null : filtered;
    }
}

