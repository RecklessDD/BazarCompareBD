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
                "{\"StartSl\":1,\"NoOfItem\":20,\"TagName\":\"%s\",\"ThumbSize\":\"lg\",\"SubUnitId\":2,\"AreaId\":0}",
                safeQuery);
        return HttpRequest.newBuilder()
                .uri(URI.create(SEARCH_API_URL))
                .timeout(Duration.ofSeconds(4))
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
        String[] queryTokens = query.toLowerCase(Locale.ROOT).trim().split("\\s+");

        for (String obj : objects) {
            String displayName = extractString(obj, "ItemDisplayName");
            if (displayName == null || displayName.isBlank()) {
                continue;
            }
            String category = extractString(obj, "ItemCategoryName");
            if (isNonFoodCategory(category)) {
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

            String unitText = resolveUnitText(displayName, rawUnit);
            if (unitText == null) {
                continue;
            }

            if (!isRelevantMatch(displayName, category, queryTokens)) {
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
                        true,
                        productUrl));
            } catch (UnitParseException ignored) {
                // Skip products without recognizable measurement units.
            }

            if (results.size() >= 12) {
                break;
            }
        }
        return results;
    }

    private static boolean isNonFoodCategory(String category) {
        if (category == null) {
            return false;
        }
        String lower = category.toLowerCase(Locale.ROOT);
        return lower.contains("personal")
                || lower.contains("beauty")
                || lower.contains("cosmetic")
                || lower.contains("household")
                || lower.contains("cleaning");
    }

    private static boolean isRelevantMatch(String displayName, String category, String[] queryTokens) {
        String hay = (displayName + " " + (category == null ? "" : category)).toLowerCase(Locale.ROOT);
        for (String token : queryTokens) {
            if (hay.contains(token)) {
                return true;
            }
            if ("miniket".equals(token) && hay.contains("minicate")) {
                return true;
            }
            if ("dal".equals(token) && hay.contains("lentil")) {
                return true;
            }
        }
        return false;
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
                return m.group(2).replace("\\/", "/").replace("\\\"", "\"");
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

    @Override
    protected List<ProductListing> buildSnapshotCatalog() {
        String url = "https://meenabazaronline.com";
        return List.of(
                listing("Meena Miniket Rice", "rice miniket staple", "৳82/-", "1 Kg", true, url),
                listing("Meena Miniket Rice 5kg", "rice miniket staple", "৳395/-", "5 Kg", true, url),
                listing("Teer Soyabean Oil", "soyabean oil cooking", "৳176/-", "1 Ltr", true, url),
                listing("Rupchanda Soyabean Oil", "soyabean oil cooking", "৳865/-", "5 Ltr", true, url),
                listing("Premium Deshi Mosur Dal", "mosur dal lentils", "৳125/-", "1 kg", true, url),
                listing("Organic Farm Eggs", "eggs dim farm", "৳160/-", "12 pcs", true, url),
                listing("Aarong UHT Milk", "milk dairy aarong", "৳96/-", "1 Ltr", false, url),
                listing("Fresh Deshi Onion", "onion peyaj vegetable", "৳96/-", "1 kg", true, url),
                listing("Deshi Potato", "potato alu vegetable", "৳46/-", "1 kg", true, url),
                listing("Deshi Sugar", "sugar chini", "৳140/-", "1 kg", true, url),
                listing("ACI Salt", "salt lobon aci", "৳41/-", "1 kg", true, url),
                listing("Teer Atta", "atta flour teer", "৳118/-", "2 kg", true, url),
                listing("Meena Broiler Chicken", "chicken meat broiler", "৳255/-", "1 kg", true, url),
                listing("Ispahani Mirzapore Tea", "tea cha ispahani", "৳218/-", "400 gm", true, url)
        );
    }
}
