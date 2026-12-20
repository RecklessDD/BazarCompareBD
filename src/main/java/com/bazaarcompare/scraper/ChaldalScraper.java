package com.bazaarcompare.scraper;

import com.bazaarcompare.exception.StoreBlockedException;
import com.bazaarcompare.exception.UnitParseException;
import com.bazaarcompare.model.ProductListing;

import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Scraper for Chaldal (chaldal.com), Bangladesh's flagship online grocery platform.
 */
public class ChaldalScraper extends AbstractGroceryScraper {

    private static final String SEARCH_API_URL = "https://catalog.chaldal.com/searchPersonalized";
    private static final String API_KEY = "e964fc2d51064efa97e94db7c64bf3d044279d4ed0ad4bdd9dce89fecc9156f0";
    private static final int PAGE_SIZE = 40;
    private static final int MAX_RESULTS = 40;

    private static final Pattern EGG_WORD_PATTERN = Pattern.compile("\\b(?:egg|eggs|dim)\\b");
    private static final Pattern CHA_WORD_PATTERN = Pattern.compile("\\bcha\\b");

    // Exclude non-food/snack noise on staple searches while keeping core grocery categories searchable.
    private static final Set<String> NOISE_TERMS = Set.of(
            "chip", "cracker", "cookie", "wafer", "nachoz", "chocolate", "candy", "misri",
            "jelly", "monaka", "shampoo", "shower gel", "hair oil", "hair growth", "toothpaste",
            "strainer", "staner", "sausage", "car wash", "engine oil",
            "milk shake", "milk drink", "zero sugar", "sugar free", "substitute"
    );

    public ChaldalScraper() {
        super("Chaldal", "chaldal.com • Live API", 49.0, 1500.0);
    }

    @Override
    protected String buildSearchUrl(String encodedQuery) {
        return "https://chaldal.com/search/" + encodedQuery;
    }

    @Override
    public List<ProductListing> search(String query) throws StoreBlockedException {
        int[] rawHitCount = new int[1];
        String body0 = executeLiveRequest(buildLiveRequest(query, 0));
        String storefrontUrl = buildSearchUrl(encodeUrlQuery(query));
        List<ProductListing> page0 = parsePage(query, body0, storefrontUrl, rawHitCount);
        if (rawHitCount[0] < PAGE_SIZE
                || page0.size() >= MAX_RESULTS
                || Thread.currentThread().isInterrupted()) {
            return page0;
        }

        try {
            String body1 = executeLiveRequest(buildLiveRequest(query, 1));
            List<ProductListing> page1 = parsePage(query, body1, storefrontUrl, new int[1]);
            if (page1.isEmpty()) {
                return page0;
            }
            List<ProductListing> merged = new ArrayList<>(Math.min(MAX_RESULTS, page0.size() + page1.size()));
            Set<String> seen = new HashSet<>();
            addUniqueListings(merged, seen, page0);
            addUniqueListings(merged, seen, page1);
            return merged;
        } catch (StoreBlockedException e) {
            if (Thread.currentThread().isInterrupted() || e.getCause() instanceof InterruptedException) {
                throw e;
            }
            return page0;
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
        return buildLiveRequest(query, 0);
    }

    private HttpRequest buildLiveRequest(String query, int pageIndex) {
        String safeQuery = LiveHtmlParser.escapeJson(query == null ? "" : query.trim());
        String payload = "{"
                + "\"apiKey\":\"" + API_KEY + "\","
                + "\"storeId\":1,"
                + "\"warehouseId\":8,"
                + "\"pageSize\":" + PAGE_SIZE + ","
                + "\"currentPageIndex\":" + pageIndex + ","
                + "\"metropolitanAreaId\":1,"
                + "\"query\":\"" + safeQuery + "\","
                + "\"productVariantId\":-1,"
                + "\"bundleId\":{\"case\":\"None\"},"
                + "\"canSeeOutOfStock\":\"true\","
                + "\"filters\":[],"
                + "\"maxOutOfStockCount\":{\"case\":\"None\"},"
                + "\"shouldShowAlternateProductsForAllOutOfStock\":{\"case\":\"Some\",\"fields\":[\"true\"]},"
                + "\"customerGuid\":{\"case\":\"None\"},"
                + "\"deliveryAreaId\":{\"case\":\"None\"},"
                + "\"shouldShowCategoryBasedRecommendations\":{\"case\":\"None\"}"
                + "}";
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
        String storefrontUrl = buildSearchUrl(encodeUrlQuery(query));
        return parsePage(query, body, storefrontUrl, new int[1]);
    }

    private List<ProductListing> parsePage(
            String query, String body, String storefrontSearchUrl, int[] rawHitCountOut) {
        List<ProductListing> results = new ArrayList<>();
        if (body == null || body.isBlank()) {
            return results;
        }
        String hitsArray = findJsonArrayField(body, "hits");
        if (hitsArray == null) {
            return results;
        }

        List<String> hitObjects = extractJsonObjects(hitsArray);
        rawHitCountOut[0] = hitObjects.size();

        String qLower = query == null ? "" : LiveHtmlParser.normalizeSpaces(query.toLowerCase(Locale.ROOT));
        String[] queryTokens = LiveHtmlParser.normalizeQueryTokens(query);

        for (String hitObj : hitObjects) {
            if (results.size() >= MAX_RESULTS) {
                break;
            }
            Map<String, String> fields = extractTopLevelFields(hitObj);
            String name = LiveHtmlParser.normalizeSpaces(fields.get("name"));
            if (name == null || name.isBlank()) {
                continue;
            }
            if (!isRelevantGroceryMatch(qLower, queryTokens, name)) {
                continue;
            }

            double price = parsePositiveDouble(fields.get("price"));
            if (price <= 0) {
                continue;
            }

            String subText = LiveHtmlParser.normalizeSpaces(fields.get("subText"));
            String unitText = resolveUnitText(subText, name, fields.get("unitQuantity"), fields.get("unitType"));

            double blockSale = parseDoubleOrDefault(fields.get("blockSale"), 0.0);
            String availability = fields.get("productAvailabilityForSelectedWarehouse");
            boolean hasStockEntry;
            if (availability == null) {
                hasStockEntry = true;
            } else if (availability.startsWith("[")) {
                hasStockEntry = availability.length() > 2;
            } else {
                hasStockEntry = !"false".equalsIgnoreCase(availability);
            }
            boolean inStock = blockSale == 0.0 && hasStockEntry;

            String slug = fields.get("slug");
            String productUrl;
            if (slug != null && !slug.isBlank()) {
                String cleanSlug = slug.trim();
                if (cleanSlug.startsWith("/")) {
                    cleanSlug = cleanSlug.substring(1);
                }
                productUrl = "https://chaldal.com/" + cleanSlug;
            } else {
                productUrl = storefrontSearchUrl;
            }
            String imageUrl = resolveImageUrl(fields);

            try {
                results.add(new ProductListing(
                        getStoreName(),
                        name,
                        query,
                        String.format(Locale.ROOT, "৳%.2f", price),
                        unitText,
                        inStock,
                        productUrl,
                        imageUrl));
            } catch (UnitParseException ignored) {
                // Skip listings without a valid unit.
            }
        }
        return results;
    }

    private static String resolveUnitText(String subText, String name, String unitQty, String unitType) {
        if (subText != null && !subText.isBlank()) {
            String cleanedSub = LiveHtmlParser.stripToleranceMarkers(subText);
            if (LiveHtmlParser.hasParseableUnit(cleanedSub)) {
                return cleanedSub;
            }
            String standalone = mapStandaloneUnit(cleanedSub);
            if (standalone != null) {
                return standalone;
            }
        }

        String cleanedName = LiveHtmlParser.stripToleranceMarkers(name);
        if (LiveHtmlParser.hasParseableUnit(cleanedName)) {
            return cleanedName;
        }

        if (unitQty != null && !unitQty.isBlank() && unitType != null && !unitType.isBlank()) {
            String combined = unitQty.trim() + " " + unitType.trim();
            if (LiveHtmlParser.hasParseableUnit(combined)) {
                return combined;
            }
        }

        String standaloneFromName = mapTrailingOrStandaloneUnit(cleanedName);
        if (standaloneFromName != null) {
            return standaloneFromName;
        }

        return (subText != null && subText.toLowerCase(Locale.ROOT).contains("pack"))
                || cleanedName.toLowerCase(Locale.ROOT).contains("pack")
                ? "1 pack"
                : "1 pc";
    }

    private static String mapStandaloneUnit(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        return switch (lower) {
            case "each", "ea", "pc", "pcs", "piece", "pieces", "per pc", "per piece" -> "1 pc";
            case "pack", "packs", "pkt", "packet", "per pack" -> "1 pack";
            case "bottle", "bottles" -> "1 bottle";
            case "jar", "jars" -> "1 jar";
            case "box", "boxes" -> "1 box";
            case "tray", "trays" -> "1 tray";
            case "pair", "pairs" -> "1 pair";
            case "combo" -> "1 pack";
            case "dozen", "doz" -> "1 dozen";
            case "hali" -> "1 hali";
            case "kg", "per kg" -> "1 kg";
            case "l", "ltr", "liter", "litre", "per ltr", "per liter" -> "1 L";
            default -> null;
        };
    }

    private static String mapTrailingOrStandaloneUnit(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.endsWith(" per kg") || lower.endsWith(" (kg)") || lower.endsWith(" kg")) {
            return "1 kg";
        }
        if (lower.endsWith(" per ltr") || lower.endsWith(" (ltr)") || lower.endsWith(" ltr") || lower.endsWith(" liter")) {
            return "1 L";
        }
        if (lower.endsWith(" tray") || lower.contains(" tray ")) {
            return "1 tray";
        }
        if (lower.endsWith(" box") || lower.contains(" box ")) {
            return "1 box";
        }
        if (lower.endsWith(" bottle") || lower.contains(" bottle ")) {
            return "1 bottle";
        }
        if (lower.endsWith(" jar") || lower.contains(" jar ")) {
            return "1 jar";
        }
        if (lower.endsWith(" pair") || lower.contains(" pair ")) {
            return "1 pair";
        }
        if (lower.endsWith(" pack") || lower.contains(" pack ") || lower.endsWith(" combo")) {
            return "1 pack";
        }
        return null;
    }

    private static boolean isRelevantGroceryMatch(String qLower, String[] queryTokens, String productName) {
        if (qLower.isEmpty()) {
            return true;
        }
        String nameLower = productName.toLowerCase(Locale.ROOT);

        for (String noise : NOISE_TERMS) {
            if (!qLower.contains(noise) && nameLower.contains(noise)) {
                return false;
            }
        }
        if (qLower.contains("chicken") && !qLower.contains("egg") && !qLower.contains("dim")
                && EGG_WORD_PATTERN.matcher(nameLower).find()) {
            return false;
        }
        if (qLower.contains("egg") && !qLower.contains("quail") && nameLower.contains("quail")) {
            return false;
        }
        if (qLower.contains("salt") && !qLower.contains("salted") && nameLower.contains("salted")) {
            return false;
        }
        if (qLower.contains("onion") && !qLower.contains("leaf") && !qLower.contains("pata")
                && !qLower.contains("spring") && !qLower.contains("flower")
                && (nameLower.contains("onion leaf") || nameLower.contains("piyaj pata")
                        || nameLower.contains("peyaj pata") || nameLower.contains("spring onion")
                        || nameLower.contains("onion flower"))) {
            return false;
        }

        for (String token : queryTokens) {
            if (!token.isEmpty() && !matchesTokenWithSynonyms(token, nameLower)) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesTokenWithSynonyms(String token, String hay) {
        if ("egg".equals(token) || "eggs".equals(token) || "dim".equals(token)) {
            return EGG_WORD_PATTERN.matcher(hay).find() || hay.contains("ডিম");
        }
        if (hay.contains(token)) {
            return true;
        }
        return switch (token) {
            case "miniket", "minicate", "minikate" ->
                    hay.contains("miniket") || hay.contains("minicate") || hay.contains("minikate");
            case "rice", "chal" -> hay.contains("rice") || hay.contains("chal") || hay.contains("চাল");
            case "oil", "tel" -> hay.contains("oil") || hay.contains("tel") || hay.contains("তেল");
            case "mosur", "moshur", "moshor", "masoor", "mushur", "lentil", "lentils" ->
                    hay.contains("mosur") || hay.contains("moshur") || hay.contains("moshor")
                            || hay.contains("masoor") || hay.contains("mushur") || hay.contains("lentil")
                            || hay.contains("মসুর");
            case "dal", "daal" -> hay.contains("dal") || hay.contains("daal")
                    || hay.contains("lentil") || hay.contains("ডাল");
            case "soyabean", "soybean" -> hay.contains("soyabean") || hay.contains("soybean") || hay.contains("সয়াবিন");
            case "onion", "peyaj", "piyaj" ->
                    hay.contains("onion") || hay.contains("peyaj") || hay.contains("piyaj") || hay.contains("পেঁয়াজ");
            case "potato", "alu" -> hay.contains("potato") || hay.contains("alu") || hay.contains("আলু");
            case "sugar", "chini" -> hay.contains("sugar") || hay.contains("chini") || hay.contains("চিনি");
            case "salt", "lobon" -> hay.contains("salt") || hay.contains("lobon") || hay.contains("লবণ");
            case "atta", "flour", "maida", "moyda" ->
                    hay.contains("atta") || hay.contains("flour") || hay.contains("maida")
                            || hay.contains("moyda") || hay.contains("আটা") || hay.contains("ময়দা");
            case "milk", "dudh" -> hay.contains("milk") || hay.contains("dudh") || hay.contains("দুধ");
            case "chicken", "murgi" -> hay.contains("chicken") || hay.contains("murgi") || hay.contains("মুরগি");
            case "tea", "cha" -> hay.contains("tea") || CHA_WORD_PATTERN.matcher(hay).find() || hay.contains("চা");
            default -> false;
        };
    }

    private static double parsePositiveDouble(String raw) {
        double val = parseDoubleOrDefault(raw, -1.0);
        return val > 0 ? val : -1.0;
    }

    private static double parseDoubleOrDefault(String raw, double defaultValue) {
        if (raw == null || raw.isBlank()) {
            return defaultValue;
        }
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private static String findJsonArrayField(String json, String fieldName) {
        String needle = "\"" + fieldName + "\"";
        int idx = 0;
        while (idx < json.length()) {
            int found = json.indexOf(needle, idx);
            if (found < 0) {
                return null;
            }
            int pos = skipWhitespace(json, found + needle.length());
            if (pos < json.length() && json.charAt(pos) == ':') {
                pos = skipWhitespace(json, pos + 1);
                if (pos < json.length() && json.charAt(pos) == '[') {
                    int end = findMatchingBracket(json, pos, '[', ']');
                    return end > pos ? json.substring(pos, end + 1) : null;
                }
            }
            idx = found + needle.length();
        }
        return null;
    }

    private static List<String> extractJsonObjects(String arrayJson) {
        List<String> objects = new ArrayList<>();
        int depth = 0;
        int objStart = -1;
        boolean inString = false;
        boolean escaped = false;

        for (int i = 0; i < arrayJson.length(); i++) {
            char c = arrayJson.charAt(i);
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
                    objects.add(arrayJson.substring(objStart, i + 1));
                    objStart = -1;
                }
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

    private static String resolveImageUrl(Map<String, String> fields) {
        for (String key : List.of("picturesUrls", "thumbnailUrls", "pictureUrl", "imageUrl")) {
            String raw = extractImageCandidate(fields.get(key));
            if (raw != null && !raw.isBlank()) {
                return normalizeChaldalImageUrl(raw);
            }
        }
        return "";
    }

    private static String normalizeChaldalImageUrl(String rawUrl) {
        String trimmed = rawUrl.trim();
        int queryStart = trimmed.indexOf('?');
        if (queryStart >= 0) {
            int pos = queryStart + 1;
            int len = trimmed.length();
            while (pos < len) {
                int amp = trimmed.indexOf('&', pos);
                int end = amp < 0 ? len : amp;
                if (trimmed.regionMatches(pos, "src=", 0, 4)) {
                    try {
                        String decoded = URLDecoder.decode(
                                trimmed.substring(pos + 4, end), StandardCharsets.UTF_8).trim();
                        if (decoded.startsWith("http://") || decoded.startsWith("https://")) {
                            return decoded;
                        }
                        if (decoded.startsWith("//")) {
                            return "https:" + decoded;
                        }
                    } catch (IllegalArgumentException ignored) {
                        // Fall back to outer URL if query parameter has malformed percent-encoding.
                    }
                }
                pos = end + 1;
            }
        }
        if (trimmed.startsWith("//")) {
            return "https:" + trimmed;
        }
        if (trimmed.startsWith("/")) {
            return "https://chaldal.com" + trimmed;
        }
        return trimmed;
    }

    private static String extractImageCandidate(String rawJsonOrUrl) {
        if (rawJsonOrUrl == null || rawJsonOrUrl.isBlank()) {
            return null;
        }
        String trimmed = rawJsonOrUrl.trim();
        if (trimmed.startsWith("[")) {
            int i = skipWhitespace(trimmed, 1);
            if (i < trimmed.length() && trimmed.charAt(i) == '"') {
                return readJsonString(trimmed, i, new int[1]);
            }
            if (i < trimmed.length() && trimmed.charAt(i) == '{') {
                int end = findMatchingBracket(trimmed, i, '{', '}');
                if (end > i) {
                    return extractImageCandidate(trimmed.substring(i, end + 1));
                }
            }
            return null;
        }
        if (trimmed.startsWith("{")) {
            Map<String, String> obj = extractTopLevelFields(trimmed);
            for (String key : List.of("url", "imageUrl", "src")) {
                String val = obj.get(key);
                if (val != null && !val.isBlank()) {
                    return val.trim();
                }
            }
            return null;
        }
        return trimmed;
    }

    private static int skipWhitespace(String s, int idx) {
        while (idx < s.length() && Character.isWhitespace(s.charAt(idx))) {
            idx++;
        }
        return idx;
    }
}
