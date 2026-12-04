package com.bazaarcompare.scraper;

import com.bazaarcompare.exception.UnitParseException;
import com.bazaarcompare.model.ProductListing;

import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scraper for Meena Bazar Online (meenabazaronline.com / mbonlineapi.com).
 */
public class MeenaBazarScraper extends AbstractGroceryScraper {

    private static final String SEARCH_API_URL = "https://mbonlineapi.com/api/front/search/product";
    private static final Pattern STRING_FIELD = Pattern.compile("\"([a-zA-Z0-9_]+)\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"");
    private static final Pattern NUMBER_FIELD = Pattern.compile("\"([a-zA-Z0-9_]+)\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)");

    public MeenaBazarScraper() {
        super("Meena Bazar", "meenabazaronline.com • Live API", 50.0, 1500.0);
    }

    @Override
    protected String buildSearchUrl(String encodedQuery) {
        return "https://meenabazaronline.com/search/" + encodedQuery;
    }

    @Override
    protected HttpRequest buildLiveRequest(String query) {
        String safeQuery = query.trim().replace("\\", "\\\\").replace("\"", "\\\"");
        String payload = String.format(
                "{\"StartSl\":1,\"NoOfItem\":40,\"TagName\":\"%s\",\"ThumbSize\":\"lg\",\"SubUnitId\":2,\"AreaId\":0}",
                safeQuery);
        return HttpRequest.newBuilder()
                .uri(URI.create(SEARCH_API_URL))
                .timeout(Duration.ofSeconds(6))
                .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36")
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();
    }

    @Override
    protected List<ProductListing> parseLiveResponse(String query, String body, String searchUrl) {
        List<ProductListing> results = new ArrayList<>();
        int prodIdx = body.indexOf("\"product\"");
        if (prodIdx < 0) {
            return results;
        }
        int arrayStart = body.indexOf('[', prodIdx);
        if (arrayStart < 0) {
            return results;
        }

        List<String> objects = extractJsonObjects(body, arrayStart);

        for (String obj : objects) {
            String displayName = extractString(obj, "ItemDisplayName");
            if (displayName == null || displayName.isBlank()) {
                continue;
            }
            String category = extractString(obj, "ItemCategoryName");
            String subCategory = extractString(obj, "ItemSubCategoryName");
            if (!LiveHtmlParser.isRelevantGroceryMatch(query, displayName, category, subCategory)) {
                continue;
            }

            double discountPrice = extractNumber(obj, "DiscountSalesPrice", -1);
            double unitPrice = extractNumber(obj, "UnitSalesPrice", -1);
            double price = discountPrice > 0 ? discountPrice : unitPrice;
            if (price <= 0) {
                continue;
            }

            double stockQty = extractNumber(obj, "StockQuantity", 0);
            String rawUnit = extractString(obj, "Unit");
            String slug = extractString(obj, "ItemSlug");
            String itemId = extractRawNumberToken(obj, "ItemId");
            String productUrl = (slug != null && itemId != null)
                    ? "https://meenabazaronline.com/product/" + itemId + "/" + slug
                    : "https://meenabazaronline.com";
            String imageUrl = extractString(obj, "ImageUrl");
            if (imageUrl == null) {
                imageUrl = "";
            }

            String unitText = resolveUnitText(displayName, rawUnit);
            if (unitText == null) {
                continue;
            }

            try {
                results.add(new ProductListing(
                        getStoreName(),
                        displayName,
                        query,
                        String.format(Locale.ROOT, "৳%.2f", price),
                        unitText,
                        stockQty > 0,
                        productUrl,
                        imageUrl));
            } catch (UnitParseException ignored) {
                // Skip products without recognizable measurement units.
            }

            if (results.size() >= 12) {
                break;
            }
        }
        return results;
    }

    private static String resolveUnitText(String displayName, String apiUnit) {
        if (hasParseableUnit(displayName)) {
            return displayName;
        }
        if (apiUnit != null) {
            String upper = apiUnit.trim().toUpperCase(Locale.ROOT);
            if ("KG".equals(upper)) {
                return "1 kg";
            }
            if ("LTR".equals(upper) || "L".equals(upper)) {
                return "1 L";
            }
            if (hasParseableUnit(apiUnit)) {
                return apiUnit;
            }
        }
        return null;
    }

    private static boolean hasParseableUnit(String text) {
        try {
            com.bazaarcompare.model.NormalizedQuantity.parse(text);
            return true;
        } catch (UnitParseException e) {
            return false;
        }
    }

    private static List<String> extractJsonObjects(String json, int arrayStart) {
        List<String> objects = new ArrayList<>();
        int depth = 0;
        int objStart = -1;
        boolean inString = false;
        boolean escaped = false;

        for (int i = arrayStart; i < json.length(); i++) {
            char c = json.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (c == '\\' && inString) {
                escaped = true;
                continue;
            }
            if (c == '"') {
                inString = !inString;
                continue;
            }
            if (inString) {
                continue;
            }
            if (c == '{') {
                if (depth == 0) {
                    objStart = i;
                }
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0 && objStart >= 0) {
                    objects.add(json.substring(objStart, i + 1));
                    objStart = -1;
                }
            } else if (c == ']' && depth == 0 && i > arrayStart) {
                break;
            }
        }
        return objects;
    }

    private static String extractString(String obj, String field) {
        Matcher m = STRING_FIELD.matcher(obj);
        while (m.find()) {
            if (field.equals(m.group(1))) {
                return m.group(2)
                        .replace("\\/", "/")
                        .replace("\\\"", "\"")
                        .replace("\\u00a0", " ")
                        .replace("\\u00A0", " ")
                        .replaceAll("\\s+", " ")
                        .trim();
            }
        }
        return null;
    }

    private static double extractNumber(String obj, String field, double defaultVal) {
        Matcher m = NUMBER_FIELD.matcher(obj);
        while (m.find()) {
            if (field.equals(m.group(1))) {
                return Double.parseDouble(m.group(2));
            }
        }
        return defaultVal;
    }

    private static String extractRawNumberToken(String obj, String field) {
        Matcher m = NUMBER_FIELD.matcher(obj);
        while (m.find()) {
            if (field.equals(m.group(1))) {
                return m.group(2);
            }
        }
        return null;
    }
}
