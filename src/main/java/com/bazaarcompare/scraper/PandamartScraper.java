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
 * Scraper for Pandamart (foodpanda Bangladesh quick-commerce).
 */
public class PandamartScraper extends AbstractGroceryScraper {

    private static final String GRAPHQL_URL = "https://bd.fd-api.com/graphql";
    private static final String VENDOR_CODE = "h5rj";
    private static final String DARKSTORE_URL = "https://www.foodpanda.com.bd/darkstore/h5rj/pandamart-bashundhara";
    private static final String PERSISTED_QUERY_HASH = "573af9c0a3b0e6e3d6af8f1ecfc5acca1621c9457d8b61047b344f6c6042c432";

    private static final Pattern INLINE_TOLERANCE_PATTERN = Pattern.compile(
            "(\\d+(?:\\.\\d+)?)\\s*\\(\\s*±\\s*\\)\\s*\\d+(?:\\.\\d+)?\\s*([a-zA-Z]+)");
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

    public PandamartScraper() {
        super("Pandamart", "foodpanda.com.bd • Live API", 39.0, 999.0);
    }

    @Override
    protected String buildSearchUrl(String encodedQuery) {
        return DARKSTORE_URL + "?q=" + encodedQuery;
    }

    @Override
    protected HttpRequest buildLiveRequest(String query) {
        String safeQuery = escapeJson(query == null ? "" : query.trim());
        String payload = "{"
                + "\"operationName\":\"InShopSearchPage\","
                + "\"variables\":{\"input\":{\"isDarkstore\":true,\"query\":\"" + safeQuery + "\",\"vendorCode\":\"" + VENDOR_CODE + "\"}},"
                + "\"extensions\":{\"clientLibrary\":{\"name\":\"@apollo/client\",\"version\":\"4.0.12\"},"
                + "\"persistedQuery\":{\"version\":1,\"sha256Hash\":\"" + PERSISTED_QUERY_HASH + "\"}}"
                + "}";
        return HttpRequest.newBuilder()
                .uri(URI.create(GRAPHQL_URL))
                .timeout(Duration.ofSeconds(6))
                .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36")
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
        String componentsArray = findJsonArrayField(body, "components");
        if (componentsArray == null) {
            return results;
        }

        for (String componentObj : extractJsonObjects(componentsArray)) {
            Map<String, String> fields = extractTopLevelFields(componentObj);
            if (!"GroceryProductData".equals(fields.get("__typename"))) {
                continue;
            }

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

            String unitText = resolveUnitText(name, fields.get("attributes"));
            if (unitText == null) {
                continue;
            }

            boolean isAvailable = "true".equalsIgnoreCase(fields.get("isAvailable"));
            double stockAmount = parseDoubleOrDefault(fields.get("stockAmount"), 0.0);
            boolean inStock = isAvailable && stockAmount > 0;

            try {
                results.add(new ProductListing(
                        getStoreName(),
                        name,
                        query,
                        String.format(Locale.ROOT, "৳%.2f", price),
                        unitText,
                        inStock,
                        true,
                        DARKSTORE_URL));
            } catch (UnitParseException ignored) {
                // Skip products without recognizable quantity units.
            }

            if (results.size() >= 15) {
                break;
            }
        }
        return results;
    }

    private static String resolveUnitText(String name, String attributesJson) {
        String cleaned = cleanTolerance(name);
        if (hasParseableUnit(cleaned)) {
            return cleaned;
        }

        String lower = cleaned.toLowerCase(Locale.ROOT);
        if (lower.contains("loose") || lower.contains("per kg") || lower.contains("per pc")) {
            if (attributesJson != null && attributesJson.startsWith("{")) {
                Map<String, String> attrs = extractTopLevelFields(attributesJson);
                String basePricingJson = attrs.get("baseUnitPricingInfo");
                if (basePricingJson != null && basePricingJson.startsWith("{")) {
                    Map<String, String> pricing = extractTopLevelFields(basePricingJson);
                    String unitName = pricing.get("unitName");
                    if ("KILOGRAM".equalsIgnoreCase(unitName)) {
                        return "1 kg";
                    }
                    if ("LITER".equalsIgnoreCase(unitName) || "LITRE".equalsIgnoreCase(unitName)) {
                        return "1 L";
                    }
                    if ("PIECE".equalsIgnoreCase(unitName)) {
                        return "1 pc";
                    }
                }
            }
        }
        return null;
    }

    private static String cleanTolerance(String text) {
        if (text == null) {
            return "";
        }
        String merged = INLINE_TOLERANCE_PATTERN.matcher(text).replaceAll("$1 $2");
        return TOLERANCE_PATTERN.matcher(merged).replaceAll(" ").replaceAll("\\s+", " ").trim();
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
        String url = "https://www.foodpanda.com.bd";
        return List.of(
                listing("Miniket Boiled Rice", "rice miniket staple", "BDT 84", "1 kg", true, url),
                listing("Rupchanda Soyabean Oil Duo", "soyabean oil cooking", "BDT 178", "2 x 500 ml", true, url),
                listing("Rupchanda Soyabean Oil 5L", "soyabean oil cooking", "BDT 870", "5 Ltr", true, url),
                listing("Mosur Dal Deshi", "mosur dal lentils", "BDT 74", "500g", true, url),
                listing("Farm Fresh Eggs (1 Hali)", "eggs dim farm", "BDT 48", "1 hali", true, url),
                listing("Farm Fresh Eggs Tray", "eggs dim farm", "BDT 144", "12 pcs", true, url),
                listing("Aarong Liquid Milk", "milk dairy aarong", "BDT 98", "1 Ltr", true, url),
                listing("Deshi Onion Pack", "onion peyaj vegetable", "BDT 62", "500gm", true, url),
                listing("Fresh Potato", "potato alu vegetable", "BDT 52", "1 kg", true, url),
                listing("Fresh White Sugar", "sugar chini", "BDT 132", "1 kg", true, url),
                listing("ACI Pure Salt", "salt lobon aci", "BDT 44", "1 kg", true, url),
                listing("Teer Atta Pack", "atta flour teer", "BDT 64", "1 kg", true, url),
                listing("Broiler Chicken Whole", "chicken meat broiler", "BDT 290", "1 kg", false, url),
                listing("Ispahani Mirzapore Tea", "tea cha ispahani", "BDT 225", "400 gm", true, url)
        );
    }
}
