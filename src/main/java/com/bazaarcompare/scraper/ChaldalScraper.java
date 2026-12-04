package com.bazaarcompare.scraper;

import com.bazaarcompare.exception.UnitParseException;
import com.bazaarcompare.model.NormalizedQuantity;
import com.bazaarcompare.model.ProductListing;

import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.ArrayList;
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
    private static final Pattern TOLERANCE_PATTERN = Pattern.compile(
            "\\(\\s*(?:±|\\+-|\\+/-)[^)]*\\)|(?:±|\\+-|\\+/-)\\s*\\d+(?:\\.\\d+)?\\s*(?:%|gm|g|kg|ml|ltr|l|pcs|pc)?",
            Pattern.CASE_INSENSITIVE);
    private static final Set<String> NOISE_TERMS = Set.of(
            "chip", "chips", "cracker", "crackers", "biscuit", "biscuits", "cookie", "cookies",
            "wafer", "wafers", "nachoz", "chocolate", "candy", "misri", "jelly", "monaka",
            "soap", "shampoo", "shower gel", "hair oil", "hair growth", "toothpaste",
            "strainer", "staner", "sausage", "noodle", "noodles", "car wash", "engine oil",
            "3 in 1", "3in1", "premix", "milk shake", "milk drink", "zero sugar",
            "sugar free", "substitute", "sachet", "combo"
    );

    public ChaldalScraper() {
        super("Chaldal", "chaldal.com • Live API", 49.0, 1500.0);
    }

    @Override
    protected String buildSearchUrl(String encodedQuery) {
        return "https://chaldal.com/search/" + encodedQuery;
    }

    @Override
    protected HttpRequest buildLiveRequest(String query) {
        String safeQuery = escapeJson(query == null ? "" : query.trim());
        String payload = "{"
                + "\"apiKey\":\"" + API_KEY + "\","
                + "\"storeId\":1,"
                + "\"warehouseId\":8,"
                + "\"pageSize\":25,"
                + "\"currentPageIndex\":0,"
                + "\"metropolitanAreaId\":1,"
                + "\"query\":\"" + safeQuery + "\","
                + "\"productVariantId\":-1,"
                + "\"bundleId\":{\"case\":\"None\"},"
                + "\"canSeeOutOfStock\":\"false\","
                + "\"filters\":[],"
                + "\"maxOutOfStockCount\":{\"case\":\"Some\",\"fields\":[0]},"
                + "\"shouldShowAlternateProductsForAllOutOfStock\":{\"case\":\"Some\",\"fields\":[\"true\"]},"
                + "\"customerGuid\":{\"case\":\"None\"},"
                + "\"deliveryAreaId\":{\"case\":\"None\"},"
                + "\"shouldShowCategoryBasedRecommendations\":{\"case\":\"None\"}"
                + "}";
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
        if (body == null || body.isBlank()) {
            return results;
        }
        String hitsArray = findJsonArrayField(body, "hits");
        if (hitsArray == null) {
            return results;
        }

        for (String hitObj : extractJsonObjects(hitsArray)) {
            Map<String, String> fields = extractTopLevelFields(hitObj);
            String name = normalizeSpaces(fields.get("name"));
            if (name == null || name.isBlank()) {
                continue;
            }
            if (!isRelevantGroceryMatch(query, name)) {
                continue;
            }

            double price = parsePositiveDouble(fields.get("price"));
            if (price <= 0) {
                continue;
            }

            String subText = normalizeSpaces(fields.get("subText"));
            String unitText = resolveUnitText(subText, name);
            if (unitText == null) {
                continue;
            }

            double blockSale = parseDoubleOrDefault(fields.get("blockSale"), 0.0);
            String availability = fields.get("productAvailabilityForSelectedWarehouse");
            boolean hasStockEntry = availability != null && availability.startsWith("[") && availability.length() > 2;
            boolean inStock = blockSale == 0.0 && hasStockEntry;

            String slug = fields.get("slug");
            String productUrl = (slug != null && !slug.isBlank())
                    ? "https://chaldal.com/" + slug
                    : searchUrl;

            try {
                results.add(new ProductListing(
                        getStoreName(),
                        name,
                        query,
                        String.format(Locale.ROOT, "৳%.2f", price),
                        unitText,
                        inStock,
                        true,
                        productUrl));
            } catch (UnitParseException ignored) {
                // Skip listings without a valid unit.
            }

            if (results.size() >= 15) {
                break;
            }
        }
        return results;
    }

    private static String resolveUnitText(String subText, String name) {
        if (subText != null && !subText.isBlank()) {
            String cleanedSub = stripTolerance(subText);
            if (hasParseableUnit(cleanedSub)) {
                return cleanedSub;
            }
            if ("each".equalsIgnoreCase(cleanedSub)) {
                return "1 pc";
            }
        }
        String cleanedName = stripTolerance(name);
        if (hasParseableUnit(cleanedName)) {
            return cleanedName;
        }
        return null;
    }

    private static String stripTolerance(String text) {
        if (text == null) {
            return "";
        }
        return TOLERANCE_PATTERN.matcher(text).replaceAll(" ").replaceAll("\\s+", " ").trim();
    }

    private static boolean hasParseableUnit(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        try {
            NormalizedQuantity.parse(text);
            return true;
        } catch (UnitParseException e) {
            return false;
        }
    }

    private static boolean isRelevantGroceryMatch(String query, String productName) {
        if (query == null || query.isBlank()) {
            return true;
        }
        String qLower = query.toLowerCase(Locale.ROOT).trim();
        String nameLower = productName.toLowerCase(Locale.ROOT);

        for (String noise : NOISE_TERMS) {
            if (!qLower.contains(noise) && nameLower.contains(noise)) {
                return false;
            }
        }
        if (qLower.contains("chicken") && !qLower.contains("egg") && !qLower.contains("dim")
                && (nameLower.contains("egg") || nameLower.contains("eggs"))) {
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

        String[] tokens = qLower.split("\\s+");
        for (String token : tokens) {
            if (!matchesTokenWithSynonyms(token, nameLower)) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesTokenWithSynonyms(String token, String hay) {
        if (hay.contains(token)) {
            return true;
        }
        return switch (token) {
            case "miniket" -> hay.contains("minicate") || hay.contains("minikate");
            case "mosur" -> hay.contains("moshur") || hay.contains("moshor")
                    || hay.contains("masoor") || hay.contains("red lentil");
            case "dal" -> hay.contains("daal") || hay.contains("lentil");
            case "soyabean" -> hay.contains("soybean");
            case "onion" -> hay.contains("peyaj") || hay.contains("piyaj");
            case "potato" -> hay.contains("alu");
            case "egg", "eggs" -> hay.contains("egg") || hay.contains("dim");
            case "sugar" -> hay.contains("chini");
            case "salt" -> hay.contains("lobon");
            case "atta" -> hay.contains("flour");
            case "milk" -> hay.contains("dudh");
            case "chicken" -> hay.contains("murgi");
            case "tea" -> hay.contains("cha");
            default -> false;
        };
    }

    private static String escapeJson(String value) {
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String normalizeSpaces(String text) {
        if (text == null) {
            return null;
        }
        return text.replace('\u00A0', ' ').replaceAll("\\s+", " ").trim();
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

    private static int skipWhitespace(String s, int idx) {
        while (idx < s.length() && Character.isWhitespace(s.charAt(idx))) {
            idx++;
        }
        return idx;
    }

    @Override
    protected List<ProductListing> buildSnapshotCatalog() {
        String url = "https://chaldal.com";
        return List.of(
                listing("Chaldal Premium Miniket Rice", "rice miniket staple", "৳ 72", "1 kg", true, url),
                listing("Chaldal Premium Miniket Rice (5kg Bag)", "rice miniket staple", "৳ 345", "5 kg", true, url),
                listing("Rupchanda Fortified Soyabean Oil", "soyabean oil cooking", "৳ 175", "1 Ltr", true, url),
                listing("Rupchanda Soyabean Oil Jar", "soyabean oil cooking", "৳ 860", "5 Ltr", true, url),
                listing("Deshi Mosur Dal (Red Lentils)", "mosur dal lentils", "৳ 72", "500 gm", true, url),
                listing("Chicken Eggs (Farm Lal Dim)", "eggs dim farm", "৳ 152", "12 pcs", true, url),
                listing("Aarong Dairy UHT Liquid Milk", "milk dairy aarong", "৳ 95", "1 Ltr", true, url),
                listing("Deshi Onion (Peyaj)", "onion peyaj vegetable", "৳ 58", "500 gm", true, url),
                listing("Regular Potato (Gol Alu)", "potato alu vegetable", "৳ 48", "1 kg", true, url),
                listing("Fresh Refined Sugar (Chini)", "sugar chini", "৳ 138", "1 kg", true, url),
                listing("ACI Pure Vacuum Salt", "salt lobon aci", "৳ 40", "1 kg", true, url),
                listing("Teer Whole Wheat Atta", "atta flour teer", "৳ 122", "2 kg", true, url),
                listing("Broiler Chicken Skinless", "chicken meat broiler", "৳ 295", "1 kg", true, url),
                listing("Ispahani Mirzapore Best Leaf Tea", "tea cha ispahani", "৳ 215", "400 gm", true, url)
        );
    }
}
