package com.bazaarcompare.scraper;

import com.bazaarcompare.exception.StoreBlockedException;
import com.bazaarcompare.exception.UnitParseException;
import com.bazaarcompare.model.ProductListing;

import java.net.URI;
import java.net.http.HttpRequest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Scraper for Meena Bazar Online (meenabazaronline.com / mbonlineapi.com).
 */
public class MeenaBazarScraper extends AbstractGroceryScraper {

    private static final String SEARCH_API_URL = "https://mbonlineapi.com/api/front/search/product";
    private static final int PAGE_SIZE = 40;
    private static final int MAX_RESULTS = 40;

    public MeenaBazarScraper() {
        super("Meena Bazar", "meenabazaronline.com • Live API", 50.0, 1500.0);
    }

    @Override
    protected String buildSearchUrl(String encodedQuery) {
        return "https://meenabazaronline.com/search/" + encodedQuery;
    }

    @Override
    public List<ProductListing> search(String query) throws StoreBlockedException {
        int[] rawHitCount = new int[1];
        String body1 = executeLiveRequest(buildLiveRequest(query, 1));
        String storefrontUrl = buildSearchUrl(encodeUrlQuery(query));
        List<ProductListing> page1 = parsePage(query, body1, storefrontUrl, rawHitCount);
        if (rawHitCount[0] < PAGE_SIZE
                || page1.size() >= MAX_RESULTS
                || Thread.currentThread().isInterrupted()) {
            return page1;
        }

        try {
            String body2 = executeLiveRequest(buildLiveRequest(query, 1 + PAGE_SIZE));
            List<ProductListing> page2 = parsePage(query, body2, storefrontUrl, new int[1]);
            if (page2.isEmpty()) {
                return page1;
            }
            List<ProductListing> merged = new ArrayList<>(Math.min(MAX_RESULTS, page1.size() + page2.size()));
            Set<String> seen = new HashSet<>();
            addUniqueListings(merged, seen, page1);
            addUniqueListings(merged, seen, page2);
            return merged;
        } catch (StoreBlockedException e) {
            if (Thread.currentThread().isInterrupted() || e.getCause() instanceof InterruptedException) {
                throw e;
            }
            return page1;
        }
    }

    private static void addUniqueListings(
            List<ProductListing> out, Set<String> seen, List<ProductListing> source) {
        for (ProductListing item : source) {
            if (out.size() >= MAX_RESULTS) {
                break;
            }
            String key = item.getProductName() + "|" + item.getQuantity().getRawText();
            if (seen.add(key)) {
                out.add(item);
            }
        }
    }

    @Override
    protected HttpRequest buildLiveRequest(String query) {
        return buildLiveRequest(query, 1);
    }

    private HttpRequest buildLiveRequest(String query, int startSl) {
        String safeQuery = LiveHtmlParser.escapeJson(query == null ? "" : query.trim());
        String payload = "{\"StartSl\":" + startSl
                + ",\"NoOfItem\":" + PAGE_SIZE
                + ",\"TagName\":\"" + safeQuery
                + "\",\"ThumbSize\":\"lg\",\"SubUnitId\":2,\"AreaId\":0}";
        return HttpRequest.newBuilder()
                .uri(URI.create(SEARCH_API_URL))
                .timeout(DEFAULT_TIMEOUT)
                .header("User-Agent", DEFAULT_USER_AGENT)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();
    }

    @Override
    protected List<ProductListing> parseLiveResponse(String query, String body, String searchUrl) {
        return parsePage(query, body, buildSearchUrl(encodeUrlQuery(query)), new int[1]);
    }

    private List<ProductListing> parsePage(
            String query, String body, String storefrontSearchUrl, int[] rawHitCountOut) {
        List<ProductListing> results = new ArrayList<>();
        if (body == null || body.isBlank()) {
            return results;
        }
        int prodIdx = body.indexOf("\"product\"");
        if (prodIdx < 0) {
            return results;
        }
        int arrayStart = body.indexOf('[', prodIdx);
        if (arrayStart < 0) {
            return results;
        }

        List<String> objects = extractJsonObjects(body, arrayStart);
        rawHitCountOut[0] = objects.size();
        String[] queryTokens = LiveHtmlParser.normalizeQueryTokens(query);

        for (String obj : objects) {
            if (results.size() >= MAX_RESULTS) {
                break;
            }
            Map<String, String> fields = extractTopLevelFields(obj);

            String displayName = LiveHtmlParser.normalizeSpaces(fields.get("ItemDisplayName"));
            if (displayName == null || displayName.isBlank()) {
                continue;
            }
            String category = LiveHtmlParser.normalizeSpaces(fields.get("ItemCategoryName"));
            String subCategory = LiveHtmlParser.normalizeSpaces(fields.get("ItemSubCategoryName"));
            if (!LiveHtmlParser.isRelevantGroceryMatch(query, queryTokens, displayName, category, subCategory)) {
                continue;
            }

            double discountPrice = parseDoubleOrDefault(fields.get("DiscountSalesPrice"), -1);
            double unitPrice = parseDoubleOrDefault(fields.get("UnitSalesPrice"), -1);
            double price = discountPrice > 0 ? discountPrice : unitPrice;
            if (price <= 0) {
                continue;
            }

            String stockRaw = fields.get("StockQuantity");
            boolean inStock = stockRaw == null || parseDoubleOrDefault(stockRaw, 0) > 0;

            String rawUnit = LiveHtmlParser.normalizeSpaces(fields.get("Unit"));
            String packSize = LiveHtmlParser.normalizeSpaces(fields.get("PackSize"));
            String slug = LiveHtmlParser.normalizeSpaces(fields.get("ItemSlug"));
            String itemId = fields.get("ItemId");
            String productUrl = (slug != null && !slug.isBlank() && itemId != null && !itemId.isBlank())
                    ? "https://meenabazaronline.com/product/" + itemId + "/" + (slug.startsWith("/") ? slug.substring(1) : slug)
                    : storefrontSearchUrl;
            String imageUrl = resolveImageUrl(fields);

            String unitText = resolveUnitText(displayName, rawUnit, packSize, slug);

            try {
                results.add(new ProductListing(
                        getStoreName(),
                        displayName,
                        query,
                        String.format(Locale.ROOT, "৳%.2f", price),
                        unitText,
                        inStock,
                        productUrl,
                        imageUrl));
            } catch (UnitParseException ignored) {
                // Skip products without recognizable measurement units.
            }
        }
        return results;
    }

    private static String resolveUnitText(
            String displayName, String apiUnit, String packSize, String slug) {
        if (LiveHtmlParser.hasParseableUnit(displayName)) {
            return displayName;
        }
        if (packSize != null && LiveHtmlParser.hasParseableUnit(packSize)) {
            return packSize;
        }
        if (apiUnit != null && !apiUnit.isBlank()) {
            if (LiveHtmlParser.hasParseableUnit(apiUnit)) {
                return apiUnit;
            }
            String upper = apiUnit.trim().toUpperCase(Locale.ROOT);
            String mapped = switch (upper) {
                case "KG" -> "1 kg";
                case "LTR", "L", "LITER", "LITRE" -> "1 L";
                case "PCS", "PC", "PIECE", "PIECES", "EACH", "EA" -> "1 pc";
                case "PACK", "PACKS", "PKT", "PACKET", "COMBO" -> "1 pack";
                case "BOTTLE", "BOTTLES" -> "1 bottle";
                case "JAR", "JARS" -> "1 jar";
                case "BOX", "BOXES" -> "1 box";
                case "TRAY", "TRAYS" -> "1 tray";
                case "PAIR", "PAIRS" -> "1 pair";
                case "DOZEN", "DOZ" -> "1 dozen";
                case "HALI" -> "1 hali";
                default -> null;
            };
            if (mapped != null) {
                return mapped;
            }
        }
        if (slug != null && !slug.isBlank()) {
            String slugLower = slug.toLowerCase(Locale.ROOT);
            if (slugLower.endsWith("-per-kg") || slugLower.endsWith("-kg")) {
                return "1 kg";
            }
            if (slugLower.endsWith("-per-ltr") || slugLower.endsWith("-ltr") || slugLower.endsWith("-liter")) {
                return "1 L";
            }
            if (slugLower.endsWith("-per-pcs") || slugLower.endsWith("-pcs")) {
                return "1 pc";
            }
            if (slugLower.endsWith("-pack")) {
                return "1 pack";
            }
        }
        return displayName.toLowerCase(Locale.ROOT).contains("pack") ? "1 pack" : "1 pc";
    }

    private static String resolveImageUrl(Map<String, String> fields) {
        for (String key : List.of(
                "ImageUrl", "imageUrl", "Image", "image",
                "ProductImage", "productImage", "ThumbImage", "thumbImage",
                "ThumbnailUrl", "thumbnailUrl", "ImageName", "imageName")) {
            String raw = fields.get(key);
            if (raw != null && !raw.isBlank()) {
                return normalizeMeenaImageUrl(raw.trim());
            }
        }
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            String keyLower = entry.getKey().toLowerCase(Locale.ROOT);
            if ((keyLower.contains("image") || keyLower.contains("thumb"))
                    && entry.getValue() != null && !entry.getValue().isBlank()) {
                String normalized = normalizeMeenaImageUrl(entry.getValue().trim());
                if (normalized.startsWith("http://") || normalized.startsWith("https://")) {
                    return normalized;
                }
            }
        }
        return "";
    }

    private static String normalizeMeenaImageUrl(String raw) {
        if (raw.startsWith("http://") || raw.startsWith("https://")) {
            return raw;
        }
        if (raw.startsWith("//")) {
            return "https:" + raw;
        }
        if (raw.startsWith("/")) {
            return "https://mbonlineapi.com" + raw;
        }
        if (raw.indexOf('/') >= 0) {
            return "https://mbonlineapi.com/" + raw;
        }
        return raw;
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

    private static Map<String, String> extractTopLevelFields(String objJson) {
        Map<String, String> fields = new LinkedHashMap<>();
        int i = skipWhitespace(objJson, 0);
        if (i >= objJson.length() || objJson.charAt(i) != '{') {
            return fields;
        }
        i++;
        while (i < objJson.length()) {
            i = skipWhitespace(objJson, i);
            if (i >= objJson.length() || objJson.charAt(i) == '}') {
                break;
            }
            if (objJson.charAt(i) == ',') {
                i++;
                continue;
            }
            if (objJson.charAt(i) != '"') {
                i++;
                continue;
            }
            int[] keyEnd = new int[1];
            String key = readJsonString(objJson, i, keyEnd);
            i = skipWhitespace(objJson, keyEnd[0]);
            if (i >= objJson.length() || objJson.charAt(i) != ':') {
                break;
            }
            i = skipWhitespace(objJson, i + 1);
            if (i >= objJson.length()) {
                break;
            }
            char valStart = objJson.charAt(i);
            if (valStart == '"') {
                int[] valEnd = new int[1];
                String value = readJsonString(objJson, i, valEnd);
                fields.put(key, value);
                i = valEnd[0];
            } else if (valStart == '{' || valStart == '[') {
                char close = valStart == '{' ? '}' : ']';
                int end = findMatchingBracket(objJson, i, valStart, close);
                if (end < 0) {
                    break;
                }
                fields.put(key, objJson.substring(i, end + 1));
                i = end + 1;
            } else {
                int start = i;
                while (i < objJson.length()) {
                    char c = objJson.charAt(i);
                    if (c == ',' || c == '}' || Character.isWhitespace(c)) {
                        break;
                    }
                    i++;
                }
                String literal = objJson.substring(start, i);
                if (!"null".equals(literal)) {
                    fields.put(key, literal);
                }
            }
        }
        return fields;
    }

    private static String readJsonString(String json, int openQuoteIdx, int[] nextIdxOut) {
        StringBuilder sb = new StringBuilder();
        int i = openQuoteIdx + 1;
        while (i < json.length()) {
            char c = json.charAt(i);
            if (c == '"') {
                nextIdxOut[0] = i + 1;
                return sb.toString();
            }
            if (c == '\\' && i + 1 < json.length()) {
                char next = json.charAt(i + 1);
                switch (next) {
                    case '"', '\\', '/' -> sb.append(next);
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'u' -> {
                        if (i + 5 < json.length()) {
                            String hex = json.substring(i + 2, i + 6);
                            try {
                                sb.append((char) Integer.parseInt(hex, 16));
                                i += 4;
                            } catch (NumberFormatException ignored) {
                                sb.append('u');
                            }
                        }
                    }
                    default -> sb.append(next);
                }
                i += 2;
            } else {
                sb.append(c);
                i++;
            }
        }
        nextIdxOut[0] = i;
        return sb.toString();
    }

    private static int findMatchingBracket(String json, int openIdx, char open, char close) {
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = openIdx; i < json.length(); i++) {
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
            if (c == open) {
                depth++;
            } else if (c == close) {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static int skipWhitespace(String s, int idx) {
        while (idx < s.length() && Character.isWhitespace(s.charAt(idx))) {
            idx++;
        }
        return idx;
    }

    private static double parseDoubleOrDefault(String raw, double defaultVal) {
        if (raw == null || raw.isBlank()) {
            return defaultVal;
        }
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            return defaultVal;
        }
    }
}
