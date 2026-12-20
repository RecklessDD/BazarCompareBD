package com.bazaarcompare.scraper;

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
import java.util.regex.Pattern;

/**
 * Scraper for Pandamart (foodpanda Bangladesh quick-commerce).
 */
public class PandamartScraper extends AbstractGroceryScraper {

    private static final String GRAPHQL_URL = "https://bd.fd-api.com/graphql";
    private static final String VENDOR_CODE = "h5rj";
    private static final String DARKSTORE_URL = "https://www.foodpanda.com.bd/darkstore/h5rj/pandamart-bashundhara";
    private static final String PERSISTED_QUERY_HASH = "573af9c0a3b0e6e3d6af8f1ecfc5acca1621c9457d8b61047b344f6c6042c432";
    private static final int MAX_RESULTS = 40;

    private static final Pattern EGG_WORD_PATTERN = Pattern.compile("\\b(?:egg|eggs|dim)\\b");
    private static final Pattern CHA_WORD_PATTERN = Pattern.compile("\\bcha\\b");

    private static final Set<String> NOISE_TERMS = Set.of(
            "chip", "cracker", "cookie", "wafer", "nachoz", "chocolate", "candy", "misri",
            "jelly", "monaka", "shampoo", "shower gel", "hair oil", "hair growth", "toothpaste",
            "strainer", "staner", "sausage", "car wash", "engine oil",
            "milk shake", "milk drink", "zero sugar", "sugar free", "substitute"
    );

    public PandamartScraper() {
        super("Pandamart", "foodpanda.com.bd • Live API", 39.0, 999.0);
    }

    @Override
    protected String buildSearchUrl(String encodedQuery) {
        return DARKSTORE_URL + "?q=" + encodedQuery;
    }

    @Override
    protected HttpRequest buildLiveRequest(String query) {
        String safeQuery = LiveHtmlParser.escapeJson(query == null ? "" : query.trim());
        String payload = "{"
                + "\"operationName\":\"InShopSearchPage\","
                + "\"variables\":{\"input\":{\"isDarkstore\":true,\"query\":\"" + safeQuery + "\",\"vendorCode\":\"" + VENDOR_CODE + "\"}},"
                + "\"extensions\":{\"clientLibrary\":{\"name\":\"@apollo/client\",\"version\":\"4.0.12\"},"
                + "\"persistedQuery\":{\"version\":1,\"sha256Hash\":\"" + PERSISTED_QUERY_HASH + "\"}}"
                + "}";
        return HttpRequest.newBuilder()
                .uri(URI.create(GRAPHQL_URL))
                .timeout(DEFAULT_TIMEOUT)
                .header("User-Agent", DEFAULT_USER_AGENT)
                .header("Content-Type", "application/json")
                .header("Accept", "application/graphql-response+json,application/json;q=0.9")
                .header("x-fp-api-key", "volo")
                .header("x-global-entity-id", "FP_BD")
                .header("x-pd-language-id", "1")
                .header("platform", "web")
                .header("locale", "en_BD")
                .header("display-context", "SDP")
                .header("perseus-client-id", "1796370361086.654129761600404185.pqihvlse7k")
                .header("perseus-session-id", "1796370361086.797767359444634151.z5fxvqjqqh")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();
    }

    @Override
    protected List<ProductListing> parseLiveResponse(String query, String body, String searchUrl) {
        List<ProductListing> results = new ArrayList<>();
        if (body == null || body.isBlank()) {
            return results;
        }
        List<String> componentArrays = findAllJsonArrayFields(body, "components");
        if (componentArrays.isEmpty()) {
            return results;
        }

        String qLower = query == null ? "" : LiveHtmlParser.normalizeSpaces(query.toLowerCase(Locale.ROOT));
        String[] queryTokens = LiveHtmlParser.normalizeQueryTokens(query);
        Set<String> seenKeys = new HashSet<>();

        for (String componentsArray : componentArrays) {
            if (results.size() >= MAX_RESULTS) {
                break;
            }
            for (String componentObj : extractJsonObjects(componentsArray)) {
                if (results.size() >= MAX_RESULTS) {
                    break;
                }
                Map<String, String> fields = extractTopLevelFields(componentObj);
                if (!"GroceryProductData".equals(fields.get("__typename"))) {
                    continue;
                }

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

                String unitText = resolveUnitText(name, fields.get("attributes"));
                String dedupeKey = name + "|" + unitText + "|" + price;
                if (!seenKeys.add(dedupeKey)) {
                    continue;
                }

                String availableRaw = fields.get("isAvailable");
                boolean isAvailable = availableRaw == null || "true".equalsIgnoreCase(availableRaw);
                String stockRaw = fields.get("stockAmount");
                boolean inStock = isAvailable && (stockRaw == null || parseDoubleOrDefault(stockRaw, 1.0) > 0);

                String imageUrl = resolveImageUrl(fields);
                String productUrl = resolveProductUrl(fields, searchUrl);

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
                    // Skip products without recognizable quantity units.
                }
            }
        }
        return results;
    }

    private static String resolveProductUrl(Map<String, String> fields, String searchUrl) {
        String rawUrl = fields.get("url");
        if (rawUrl != null && !rawUrl.isBlank()) {
            String trimmed = rawUrl.trim();
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                return trimmed;
            }
            if (trimmed.startsWith("/")) {
                return "https://www.foodpanda.com.bd" + trimmed;
            }
        }
        String slug = fields.get("slug");
        if (slug != null && !slug.isBlank()) {
            String cleanSlug = slug.trim();
            if (cleanSlug.startsWith("/")) {
                cleanSlug = cleanSlug.substring(1);
            }
            return DARKSTORE_URL + "/" + cleanSlug;
        }
        String productId = fields.get("productID");
        if (productId == null || productId.isBlank()) {
            productId = fields.get("productId");
        }
        if (productId == null || productId.isBlank()) {
            productId = fields.get("id");
        }
        if (productId != null && !productId.isBlank()) {
            return DARKSTORE_URL + "?product=" + productId.trim();
        }
        return (searchUrl != null && searchUrl.startsWith("http") && !searchUrl.contains("fd-api.com"))
                ? searchUrl
                : DARKSTORE_URL;
    }

    private static String resolveUnitText(String name, String attributesJson) {
        String cleaned = LiveHtmlParser.stripToleranceMarkers(name);
        if (LiveHtmlParser.hasParseableUnit(cleaned)) {
            return cleaned;
        }

        if (attributesJson != null && attributesJson.startsWith("{")) {
            Map<String, String> attrs = extractTopLevelFields(attributesJson);
            for (String key : List.of("weight", "size", "packSize", "packaging", "unit")) {
                String attrVal = LiveHtmlParser.normalizeSpaces(attrs.get(key));
                if (attrVal != null && LiveHtmlParser.hasParseableUnit(attrVal)) {
                    return attrVal;
                }
            }
            String basePricingJson = attrs.get("baseUnitPricingInfo");
            if (basePricingJson != null && basePricingJson.startsWith("{")) {
                Map<String, String> pricing = extractTopLevelFields(basePricingJson);
                String unitName = pricing.get("unitName");
                if (unitName != null) {
                    String mapped = mapPricingUnitName(unitName);
                    if (mapped != null) {
                        return mapped;
                    }
                }
            }
        }

        String lower = cleaned.toLowerCase(Locale.ROOT);
        if (lower.contains("per kg") || lower.endsWith(" kg") || lower.endsWith(" (kg)")) {
            return "1 kg";
        }
        if (lower.contains("per ltr") || lower.endsWith(" ltr") || lower.endsWith(" liter") || lower.endsWith(" (ltr)")) {
            return "1 L";
        }
        if (lower.contains("tray")) {
            return "1 tray";
        }
        if (lower.contains("box")) {
            return "1 box";
        }
        if (lower.contains("bottle")) {
            return "1 bottle";
        }
        if (lower.contains("jar")) {
            return "1 jar";
        }
        if (lower.contains("pair")) {
            return "1 pair";
        }
        if (lower.contains("pack") || lower.contains("combo")) {
            return "1 pack";
        }
        return "1 pc";
    }

    private static String mapPricingUnitName(String unitName) {
        String upper = unitName.trim().toUpperCase(Locale.ROOT);
        return switch (upper) {
            case "KILOGRAM", "KG" -> "1 kg";
            case "LITER", "LITRE", "LTR", "L" -> "1 L";
            case "PIECE", "PCS", "PC", "EACH" -> "1 pc";
            case "PACK", "PACKET", "PKT" -> "1 pack";
            case "BOTTLE" -> "1 bottle";
            case "JAR" -> "1 jar";
            case "BOX" -> "1 box";
            case "TRAY" -> "1 tray";
            case "PAIR" -> "1 pair";
            case "DOZEN" -> "1 dozen";
            case "HALI" -> "1 hali";
            default -> null;
        };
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

    private static List<String> findAllJsonArrayFields(String json, String fieldName) {
        List<String> arrays = new ArrayList<>();
        String needle = "\"" + fieldName + "\"";
        int idx = 0;
        while (idx < json.length()) {
            int found = json.indexOf(needle, idx);
            if (found < 0) {
                break;
            }
            int pos = skipWhitespace(json, found + needle.length());
            if (pos < json.length() && json.charAt(pos) == ':') {
                pos = skipWhitespace(json, pos + 1);
                if (pos < json.length() && json.charAt(pos) == '[') {
                    int end = findMatchingBracket(json, pos, '[', ']');
                    if (end > pos) {
                        arrays.add(json.substring(pos, end + 1));
                        idx = end + 1;
                        continue;
                    }
                }
            }
            idx = found + needle.length();
        }
        return arrays;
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
        for (String key : List.of("urls", "images", "imageUrls", "imageUrl", "image", "logo", "thumbnail", "picture")) {
            String candidate = extractImageCandidate(fields.get(key));
            if (candidate != null && !candidate.isBlank()) {
                return normalizePandamartImageUrl(candidate);
            }
        }
        return "";
    }

    private static String extractImageCandidate(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            return null;
        }
        String trimmed = rawValue.trim();
        if (trimmed.startsWith("[")) {
            int i = skipWhitespace(trimmed, 1);
            if (i < trimmed.length() && trimmed.charAt(i) == '"') {
                String value = readJsonString(trimmed, i, new int[1]);
                return value.isBlank() ? null : value.trim();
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
            for (String nestedKey : List.of("url", "imageUrl", "src")) {
                String val = obj.get(nestedKey);
                if (val != null && !val.isBlank()) {
                    return val.trim();
                }
            }
            return null;
        }
        return trimmed;
    }

    private static String normalizePandamartImageUrl(String url) {
        String trimmed = url.trim();
        if (trimmed.startsWith("//")) {
            return "https:" + trimmed;
        }
        if (trimmed.startsWith("/")) {
            return "https://www.foodpanda.com.bd" + trimmed;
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
