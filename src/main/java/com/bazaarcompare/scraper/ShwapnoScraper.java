package com.bazaarcompare.scraper;

import com.bazaarcompare.exception.UnitParseException;
import com.bazaarcompare.model.NormalizedQuantity;
import com.bazaarcompare.model.ProductListing;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Scraper for Shwapno (shwapno.com), Bangladesh's largest supermarket chain.
 */
public class ShwapnoScraper extends AbstractGroceryScraper {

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

    public ShwapnoScraper() {
        super("Shwapno", "shwapno.com • Live API", 59.0, 1200.0);
    }

    @Override
    protected String buildSearchUrl(String encodedQuery) {
        return "https://www.shwapno.com/api/search?q=" + encodedQuery + "&pageNumber=1&requestType=0";
    }

    @Override
    protected HttpRequest buildLiveRequest(String query) {
        String encoded = URLEncoder.encode(query == null ? "" : query.trim(), StandardCharsets.UTF_8);
        String searchUrl = buildSearchUrl(encoded);
        return HttpRequest.newBuilder()
                .uri(URI.create(searchUrl))
                .timeout(Duration.ofSeconds(6))
                .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36")
                .header("Accept", "application/json")
                .header("Accept-Language", "en-US,en;q=0.9")
                .GET()
                .build();
    }

    @Override
    protected List<ProductListing> parseLiveResponse(String query, String body, String searchUrl) {
        List<ProductListing> results = new ArrayList<>();
        if (body == null || body.isBlank()) {
            return results;
        }
        String productsArray = findJsonArrayField(body, "products");
        if (productsArray == null) {
            return results;
        }

        for (String wrapperObj : extractJsonObjects(productsArray)) {
            Map<String, String> wrapperFields = extractTopLevelFields(wrapperObj);
            String productJson = wrapperFields.get("product");
            Map<String, String> prod = (productJson != null && productJson.startsWith("{"))
                    ? extractTopLevelFields(productJson)
                    : wrapperFields;

            String name = normalizeSpaces(prod.get("name"));
            if (name == null || name.isBlank()) {
                continue;
            }
            if (!isRelevantGroceryMatch(query, name)) {
                continue;
            }

            double price = extractPriceValue(prod.get("price"));
            if (price <= 0) {
                continue;
            }

            String seName = normalizeSpaces(prod.get("seName"));
            String apiUnit = normalizeSpaces(prod.get("unit"));
            String unitText = resolveUnitText(name, apiUnit, seName);
            if (unitText == null) {
                continue;
            }

            String stock = prod.get("stock");
            boolean allowAddToCart = "true".equalsIgnoreCase(prod.get("allowAddToCart"));
            boolean inStock = "InStock".equalsIgnoreCase(stock) && allowAddToCart;

            String productUrl = (seName != null && !seName.isBlank())
                    ? "https://www.shwapno.com/" + seName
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
                // Skip products without recognizable quantity units.
            }

            if (results.size() >= 15) {
                break;
            }
        }
        return results;
    }

    private static double extractPriceValue(String priceObjJson) {
        if (priceObjJson == null || priceObjJson.isBlank()) {
            return -1.0;
        }
        if (priceObjJson.startsWith("{")) {
            Map<String, String> priceFields = extractTopLevelFields(priceObjJson);
            double val = parsePositiveDouble(priceFields.get("priceValue"));
            if (val > 0) {
                return val;
            }
            String formatted = priceFields.get("price");
            if (formatted != null) {
                try {
                    return ProductListing.parsePriceBdt(formatted);
                } catch (IllegalArgumentException ignored) {
                }
            }
            return -1.0;
        }
        return parsePositiveDouble(priceObjJson);
    }

    private static String resolveUnitText(String name, String apiUnit, String seName) {
        String cleaned = cleanTolerance(name);
        if (hasParseableUnit(cleaned)) {
            return cleaned;
        }

        if (apiUnit != null) {
            String unitLower = apiUnit.trim().toLowerCase(Locale.ROOT);
            if ("kg".equals(unitLower)) {
                return "1 kg";
            }
            if ("ltr".equals(unitLower) || "liter".equals(unitLower) || "litre".equals(unitLower) || "l".equals(unitLower)) {
                return "1 L";
            }
        }

        String nameLower = cleaned.toLowerCase(Locale.ROOT);
        if (nameLower.matches(".*\\bkg\\)?$")) {
            return "1 kg";
        }
        if (nameLower.matches(".*\\b(ltr|liter|litre)\\)?$")) {
            return "1 L";
        }

        String seLower = seName == null ? "" : seName.toLowerCase(Locale.ROOT);
        if (apiUnit != null && ("piece".equalsIgnoreCase(apiUnit) || "pcs".equalsIgnoreCase(apiUnit))
                && (nameLower.contains("loose") || seLower.contains("loose") || seLower.endsWith("-per-pcs"))) {
            return "1 pc";
        }

        if (seLower.endsWith("-per-kg") || seLower.endsWith("-kg")) {
            return "1 kg";
        }
        if (seLower.endsWith("-per-ltr") || seLower.endsWith("-ltr") || seLower.endsWith("-liter")) {
            return "1 L";
        }
        if (seLower.endsWith("-per-pcs")) {
            return "1 pc";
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

    private static String normalizeSpaces(String text) {
        if (text == null) {
            return null;
        }
        return text.replace('\u00A0', ' ').replaceAll("\\s+", " ").trim();
    }

    private static double parsePositiveDouble(String raw) {
        if (raw == null || raw.isBlank()) {
            return -1.0;
        }
        try {
            double val = Double.parseDouble(raw.trim());
            return val > 0 ? val : -1.0;
        } catch (NumberFormatException e) {
            return -1.0;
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
        String url = "https://www.shwapno.com";
        return List.of(
                listing("Aarong Miniket Rice", "rice miniket staple", "Tk. 81.00", "1 kg", true, url),
                listing("Pran Miniket Rice Bulk", "rice miniket staple", "Tk. 385.00", "5 kg", true, url),
                listing("Rupchanda Soyabean Oil", "soyabean oil cooking", "Tk. 172.00", "1 Litre", true, url),
                listing("Teer Soyabean Oil Jar", "soyabean oil cooking", "Tk. 815.00", "5 Litres", true, url),
                listing("Shwapno Deshi Mosur Dal", "mosur dal lentils", "Tk. 138.00", "1 kg", true, url),
                listing("Farm Brown Eggs", "eggs dim farm", "Tk. 156.00", "1 dozen", true, url),
                listing("Pran UHT Full Cream Milk", "milk dairy pran", "Tk. 92.00", "1 Ltr", true, url),
                listing("Deshi Onion (Net Wt)", "onion peyaj vegetable", "Tk. 112.00", "1 kg", true, url),
                listing("Diamond Potato", "potato alu vegetable", "Tk. 45.00", "1 kg", true, url),
                listing("Teer Refined Sugar", "sugar chini", "Tk. 135.00", "1 kg", true, url),
                listing("ACI Pure Salt", "salt lobon aci", "Tk. 42.00", "1 kg", true, url),
                listing("Teer Atta Family Pack", "atta flour teer", "Tk. 115.00", "2 kg", true, url),
                listing("Fresh Broiler Chicken Dressed", "chicken meat broiler", "Tk. 285.00", "1 kg", true, url),
                listing("Ispahani Mirzapore Tea", "tea cha ispahani", "Tk. 112.00", "200 gm", true, url)
        );
    }
}
