package com.bazaarcompare.scraper;

import com.bazaarcompare.exception.UnitParseException;
import com.bazaarcompare.model.ProductListing;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared best-effort parser for static HTML / JSON-LD product snippets returned by live endpoints.
 */
final class LiveHtmlParser {

    private static final Pattern JSON_LD_NAME = Pattern.compile("\"name\"\\s*:\\s*\"([^\"]{3,120})\"");
    private static final Pattern JSON_LD_PRICE = Pattern.compile("\"price\"\\s*:\\s*\"?(\\d+(?:\\.\\d+)?)\"?");

    private LiveHtmlParser() {
    }

    static List<ProductListing> extractJsonLdProducts(
            String storeName, String query, String body, String searchUrl) {
        List<ProductListing> results = new ArrayList<>();
        if (body == null || !body.contains("\"@type\":\"Product\"") && !body.contains("\"@type\": \"Product\"")) {
            return results;
        }

        String[] chunks = body.split("\"@type\"\\s*:\\s*\"Product\"");
        String queryLower = query.toLowerCase(Locale.ROOT);
        for (int i = 1; i < chunks.length && results.size() < 12; i++) {
            String snippet = chunks[i].substring(0, Math.min(chunks[i].length(), 1500));
            Matcher nameMatcher = JSON_LD_NAME.matcher(snippet);
            Matcher priceMatcher = JSON_LD_PRICE.matcher(snippet);
            if (nameMatcher.find() && priceMatcher.find()) {
                String name = nameMatcher.group(1).trim();
                String price = "৳ " + priceMatcher.group(1);
                if (!name.toLowerCase(Locale.ROOT).contains(queryLower)) {
                    continue;
                }
                try {
                    results.add(new ProductListing(
                            storeName,
                            name,
                            query,
                            price,
                            name,
                            !snippet.contains("OutOfStock"),
                            true,
                            searchUrl));
                } catch (UnitParseException ignored) {
                    // Skip products whose title has no parseable unit when scraping live JSON-LD.
                }
            }
        }
        return results;
    }
}
