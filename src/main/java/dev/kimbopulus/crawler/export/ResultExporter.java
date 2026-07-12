package dev.kimbopulus.crawler.export;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import dev.kimbopulus.crawler.engine.CrawlReport;
import dev.kimbopulus.crawler.model.PageRecord;
import dev.kimbopulus.crawler.stats.CrawlStatsSnapshot;

import java.io.BufferedWriter;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ResultExporter {
    public void export(CrawlReport report, Path outputDirectory) throws IOException {
        Files.createDirectories(outputDirectory);
        writeJson(report, outputDirectory.resolve("crawl-results.json"));
        writeCsv(report, outputDirectory.resolve("crawl-results.csv"));
        writeDot(report, outputDirectory.resolve("crawl-graph.dot"));
    }

    private void writeJson(CrawlReport report, Path path) throws IOException {
        ObjectMapper mapper = new ObjectMapper()
                .enable(SerializationFeature.INDENT_OUTPUT);
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("stopReason", report.stopReason().name());
        root.put("durationMillis", report.duration().toMillis());
        root.put("stats", statsMap(report.stats()));
        root.put("pages", report.pages().stream().map(this::pageMap).toList());
        mapper.writeValue(path.toFile(), root);
    }

    private Map<String, Object> statsMap(CrawlStatsSnapshot stats) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("discoveredUrls", stats.discoveredUrls());
        values.put("scheduledUrls", stats.scheduledUrls());
        values.put("completedFetches", stats.completedFetches());
        values.put("successfulHtmlPages", stats.successfulHtmlPages());
        values.put("failedPages", stats.failedPages());
        values.put("skippedNonHtmlResources", stats.skippedNonHtmlResources());
        values.put("skippedByPolicy", stats.skippedByPolicy());
        values.put("duplicateUrls", stats.duplicateUrls());
        values.put("averageFetchMillis", stats.averageFetchTime().toMillis());
        values.put("maximumFetchMillis", stats.maximumFetchTime().toMillis());
        values.put("pagesPerSecond", stats.pagesPerSecond());
        values.put("statusCodes", stats.statusCodes());
        values.put("errorsByType", stats.errorsByType());
        values.put("pagesByDomain", stats.pagesByDomain());
        return values;
    }

    private Map<String, Object> pageMap(PageRecord page) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("requestedUrl", page.requestedUrl().toString());
        values.put("finalUrl", page.finalUrl().toString());
        values.put("depth", page.depth());
        values.put("parentUrl", page.parentUrl() == null ? null : page.parentUrl().toString());
        values.put("statusCode", page.statusCode());
        values.put("contentType", page.contentType());
        values.put("title", page.title());
        values.put("links", page.links().stream().map(URI::toString).toList());
        values.put("fetchMillis", page.fetchDuration().toMillis());
        values.put("contentSize", page.contentSize());
        values.put("failureType", page.failureType().name());
        values.put("failureReason", page.failureReason());
        values.put("completedAt", page.completedAt().toString());
        return values;
    }

    private void writeCsv(CrawlReport report, Path path) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            writer.write("requested_url,final_url,depth,status_code,content_type,title,links,fetch_ms,"
                    + "content_size,failure_type,failure_reason");
            writer.newLine();
            for (PageRecord page : report.pages()) {
                List<String> values = new ArrayList<>();
                values.add(page.requestedUrl().toString());
                values.add(page.finalUrl().toString());
                values.add(Integer.toString(page.depth()));
                values.add(Integer.toString(page.statusCode()));
                values.add(page.contentType());
                values.add(page.title());
                values.add(Integer.toString(page.links().size()));
                values.add(Long.toString(page.fetchDuration().toMillis()));
                values.add(Long.toString(page.contentSize()));
                values.add(page.failureType().name());
                values.add(page.failureReason());
                writer.write(values.stream().map(this::csv).collect(java.util.stream.Collectors.joining(",")));
                writer.newLine();
            }
        }
    }

    private String csv(String value) {
        String safe = value == null ? "" : value;
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }

    private void writeDot(CrawlReport report, Path path) throws IOException {
        Map<URI, String> nodeIds = new HashMap<>();
        for (int index = 0; index < report.pages().size(); index++) {
            nodeIds.put(report.pages().get(index).requestedUrl(), "n" + index);
        }

        try (BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            writer.write("digraph crawl {");
            writer.newLine();
            writer.write("  rankdir=LR;");
            writer.newLine();
            for (PageRecord page : report.pages()) {
                String color = page.succeeded() ? "#d9ead3" : "#f4cccc";
                writer.write("  " + nodeIds.get(page.requestedUrl())
                        + " [label=\"" + dot(page.requestedUrl().toString())
                        + "\", style=filled, fillcolor=\"" + color + "\"];");
                writer.newLine();
            }
            for (PageRecord page : report.pages()) {
                String source = nodeIds.get(page.requestedUrl());
                for (URI link : page.links()) {
                    String target = nodeIds.get(link);
                    if (target != null) {
                        writer.write("  " + source + " -> " + target + ";");
                        writer.newLine();
                    }
                }
            }
            writer.write("}");
            writer.newLine();
        }
    }

    private String dot(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}

