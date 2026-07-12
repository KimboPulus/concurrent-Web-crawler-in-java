package dev.kimbopulus.crawler;

import dev.kimbopulus.crawler.cli.CliOptions;
import dev.kimbopulus.crawler.engine.CrawlReport;
import dev.kimbopulus.crawler.engine.CrawlerEngine;
import dev.kimbopulus.crawler.export.ResultExporter;
import dev.kimbopulus.crawler.progress.ConsoleProgressListener;
import dev.kimbopulus.crawler.stats.CrawlStatsSnapshot;

import java.io.IOException;
import java.io.PrintStream;

public final class CrawlerApp {
    private CrawlerApp() {
    }

    public static void main(String[] args) {
        int exitCode = run(args, System.out, System.err);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        if (args.length == 0 || java.util.Arrays.asList(args).contains("--help")) {
            out.println(CliOptions.usage());
            return 0;
        }

        try {
            CliOptions options = CliOptions.parse(args);
            CrawlerEngine engine = new CrawlerEngine(
                    options.config(),
                    new ConsoleProgressListener(out)
            );
            Runtime.getRuntime().addShutdownHook(new Thread(engine::cancel));

            CrawlReport report = engine.crawl();
            new ResultExporter().export(report, options.outputDirectory());
            printSummary(report, options, out);
            return 0;
        } catch (IllegalArgumentException exception) {
            err.println("Error: " + exception.getMessage());
            err.println();
            err.println(CliOptions.usage());
            return 2;
        } catch (IOException exception) {
            err.println("Could not write crawl results: " + exception.getMessage());
            return 3;
        }
    }

    private static void printSummary(
            CrawlReport report,
            CliOptions options,
            PrintStream out
    ) {
        CrawlStatsSnapshot stats = report.stats();
        out.println();
        out.println("Crawl finished.");
        out.printf("Stop reason: %s%n", report.stopReason());
        out.printf("Completed fetches: %d%n", stats.completedFetches());
        out.printf("Successful HTML pages: %d%n", stats.successfulHtmlPages());
        out.printf("Failed pages: %d%n", stats.failedPages());
        out.printf("Skipped non-HTML resources: %d%n", stats.skippedNonHtmlResources());
        out.printf("Duplicate URLs ignored: %d%n", stats.duplicateUrls());
        out.printf("Average fetch time: %d ms%n", stats.averageFetchTime().toMillis());
        out.printf("Total crawl time: %.2f s%n", report.duration().toMillis() / 1_000.0);
        out.printf("Pages per second: %.2f%n", stats.pagesPerSecond());
        out.printf("Results: %s%n", options.outputDirectory().toAbsolutePath());
    }
}

