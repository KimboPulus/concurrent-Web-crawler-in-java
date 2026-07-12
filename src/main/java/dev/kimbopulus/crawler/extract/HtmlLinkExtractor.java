package dev.kimbopulus.crawler.extract;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

import java.net.URI;
import java.util.List;

public final class HtmlLinkExtractor {
    public ExtractionResult extract(URI pageUrl, String html) {
        Document document = Jsoup.parse(html, pageUrl.toString());
        List<String> links = document.select("a[href]").stream()
                .map(element -> element.absUrl("href"))
                .filter(link -> !link.isBlank())
                .toList();
        return new ExtractionResult(document.title(), links);
    }

    public record ExtractionResult(String title, List<String> links) {
        public ExtractionResult {
            links = List.copyOf(links);
        }
    }
}

