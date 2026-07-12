package dev.kimbopulus.crawler.export;

import dev.kimbopulus.crawler.engine.CrawlReport;
import dev.kimbopulus.crawler.engine.CrawlStopReason;
import dev.kimbopulus.crawler.model.FailureType;
import dev.kimbopulus.crawler.model.PageRecord;
import dev.kimbopulus.crawler.stats.CrawlStatsSnapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ResultExporterTest {
    @Test
    void writesAllExportFormats(@TempDir Path directory) throws Exception {
        URI url = URI.create("https://example.com/");
        PageRecord page = new PageRecord(
                url,
                url,
                0,
                null,
                200,
                "text/html",
                "Example",
                List.of(),
                Duration.ofMillis(10),
                100,
                FailureType.NONE,
                null,
                Instant.parse("2026-01-01T00:00:00Z")
        );
        CrawlStatsSnapshot stats = new CrawlStatsSnapshot(
                1, 1, 1, 1, 0, 0, 0, 0, 0, 0,
                Duration.ofMillis(10), Duration.ofMillis(10), 1.0,
                Map.of(200, 1L), Map.of(), Map.of("example.com", 1L)
        );
        CrawlReport report = new CrawlReport(
                CrawlStopReason.FRONTIER_EXHAUSTED,
                Duration.ofSeconds(1),
                stats,
                List.of(page)
        );

        new ResultExporter().export(report, directory);

        assertTrue(Files.size(directory.resolve("crawl-results.json")) > 0);
        assertTrue(Files.size(directory.resolve("crawl-results.csv")) > 0);
        assertTrue(Files.size(directory.resolve("crawl-graph.dot")) > 0);
    }
}
