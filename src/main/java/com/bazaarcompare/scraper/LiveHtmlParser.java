package com.bazaarcompare.scraper;

import com.bazaarcompare.exception.UnitParseException;
import com.bazaarcompare.model.NormalizedQuantity;
import com.bazaarcompare.model.ProductListing;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared best-effort parser, text normalizer, and grocery relevance filters for live store responses.
 */
final class LiveHtmlParser {

    private static final int MAX_JSON_LD_RESULTS = 40;
    private static final String[] EMPTY_TOKENS = new String[0];

    private static final Pattern JSON_LD_SPLIT = Pattern.compile("\"@type\"\\s*:\\s*\"Product\"");
    private static final Pattern JSON_LD_NAME = Pattern.compile("\"name\"\\s*:\\s*\"([^\"]{3,160})\"");
    private static final Pattern JSON_LD_PRICE = Pattern.compile("\"price\"\\s*:\\s*\"?(\\d+(?:\\.\\d+)?)\"?");
    private static final Pattern JSON_LD_IMAGE = Pattern.compile("\"image\"\\s*:\\s*\"(https?://[^\"]+)\"");
    private static final Pattern JSON_LD_URL = Pattern.compile("\"url\"\\s*:\\s*\"(https?://[^\"]+)\"");
    private static final Pattern HREF_PATTERN = Pattern.compile("(?i)\\bhref\\s*=\\s*[\"']([^\"'#]+)[\"']");

    private static final Pattern PAD_WORDS_PATTERN = Pattern.compile(
            "(?<=[a-z])(?=[0-9])|(?<=[0-9])(?=[a-z])|[^a-z0-9\\u0980-\\u09FF]+");
    private static final Pattern INLINE_TOLERANCE_PATTERN = Pattern.compile(
            "(\\d+(?:\\.\\d+)?)\\s*\\(\\s*±\\s*\\)\\s*\\d+(?:\\.\\d+)?\\s*([a-zA-Z]+)");
    private static final Pattern TOLERANCE_PAREN_PATTERN = Pattern.compile(
            "\\(\\s*(?:±|\\+-|\\+/-)[^)]*\\)");
    private static final Pattern TOLERANCE_PHRASE_PATTERN = Pattern.compile(
            "(?:±|\\+-|\\+/-)\\s*\\d+(?:\\.\\d+)?\\s*(?:%|gm|g|kg|ml|ltr|l|pcs|pc)?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TOLERANCE_SYMBOL_PATTERN = Pattern.compile("(?:±|\\+-|\\+/-)");

    private static final Set<String> NON_FOOD_CATEGORY_WORDS = Set.of(
            "household", "kitchenware", "plastic", "cosmetic", "cosmetics",
            "toiletries", "stationery", "electronics", "diaper", "diapers", "sanitary"
    );
    private static final List<String> NON_FOOD_CATEGORY_PHRASES = List.of(
            "general merchandise", "house hold", "kitchen ware", "oral care",
            "hair care", "face care", "skin care", "home care", "baby care", "pet care", "pet food"
    );
    private static final List<String> NON_FOOD_TITLE_PHRASES = List.of(
            "toothpaste", "t paste", "t.paste", "mouthwash", "shampoo", "hair oil",
            "h.serum", "facewash", "face wash", "toilet soap", "floor cleaner",
            "dishwashing", "glass cleaner", "grease remover", "strainer", "salt pot",
            "egg storage", "dal ghutni", "cat food", "dog food", "pet food",
            "pedigree", "whiskas"
    );

    private LiveHtmlParser() {
    }

    static List<ProductListing> extractJsonLdProducts(
            String storeName, String query, String body, String searchUrl) {
        List<ProductListing> results = new ArrayList<>();
        if (body == null || (!body.contains("\"@type\":\"Product\"") && !body.contains("\"@type\": \"Product\""))) {
            return results;
        }

        String[] chunks = JSON_LD_SPLIT.split(body);
        String[] queryTokens = normalizeQueryTokens(query);
        for (int i = 1; i < chunks.length && results.size() < MAX_JSON_LD_RESULTS; i++) {
            String snippet = chunks[i].substring(0, Math.min(chunks[i].length(), 1500));
            Matcher nameMatcher = JSON_LD_NAME.matcher(snippet);
            Matcher priceMatcher = JSON_LD_PRICE.matcher(snippet);
            if (nameMatcher.find() && priceMatcher.find()) {
                String name = normalizeSpaces(unescapeHtml(nameMatcher.group(1)));
                if (!isRelevantGroceryMatch(query, queryTokens, name, null, null)) {
                    continue;
                }
                String price = "৳ " + priceMatcher.group(1);
                Matcher imageMatcher = JSON_LD_IMAGE.matcher(snippet);
                String imageUrl = imageMatcher.find() ? imageMatcher.group(1).trim() : "";
                Matcher urlMatcher = JSON_LD_URL.matcher(snippet);
                String productUrl = urlMatcher.find() ? urlMatcher.group(1).trim() : searchUrl;
                String unitText = hasParseableUnit(name) ? name : "1 pc";
                try {
                    results.add(new ProductListing(
                            storeName,
                            name,
                            query,
                            price,
                            unitText,
                            !snippet.contains("OutOfStock"),
                            productUrl,
                            imageUrl));
                } catch (UnitParseException ignored) {
                    // Skip products with invalid price/quantity.
                }
            }
        }
        return results;
    }

    /**
     * Collapses non-breaking spaces and runs of whitespace into a single space without regex compilation.
     */
    static String normalizeSpaces(String text) {
        if (text == null) {
            return null;
        }
        int len = text.length();
        if (len == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder(len);
        boolean lastWasSpace = true;
        for (int i = 0; i < len; i++) {
            char c = text.charAt(i);
            if (c == '\u00A0' || Character.isWhitespace(c)) {
                if (!lastWasSpace) {
                    sb.append(' ');
                    lastWasSpace = true;
                }
            } else {
                sb.append(c);
                lastWasSpace = false;
            }
        }
        int outLen = sb.length();
        if (outLen > 0 && sb.charAt(outLen - 1) == ' ') {
            sb.setLength(outLen - 1);
        }
        return sb.toString();
    }

    /**
     * Strips tolerance notation like "(± 50 gm)" when another unit remains, while preserving
     * weights like "± 500 gm" -> "500 gm" when it is the only quantity in the text.
     */
    static String stripToleranceMarkers(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String merged = INLINE_TOLERANCE_PATTERN.matcher(text).replaceAll("$1 $2");
        String withoutParen = TOLERANCE_PAREN_PATTERN.matcher(merged).replaceAll(" ");
        if (!withoutParen.equals(merged) && hasParseableUnit(withoutParen)) {
            merged = withoutParen;
        }
        String withoutPhrase = TOLERANCE_PHRASE_PATTERN.matcher(merged).replaceAll(" ");
        if (!withoutPhrase.equals(merged) && hasParseableUnit(withoutPhrase)) {
            return normalizeSpaces(withoutPhrase);
        }
        String cleaned = TOLERANCE_SYMBOL_PATTERN.matcher(merged).replaceAll(" ");
        return normalizeSpaces(cleaned);
    }

    static String[] normalizeQueryTokens(String query) {
        if (query == null) {
            return EMPTY_TOKENS;
        }
        String normalized = normalizeSpaces(query.toLowerCase(Locale.ROOT));
        if (normalized.isEmpty()) {
            return EMPTY_TOKENS;
        }
        List<String> tokens = new ArrayList<>(4);
        int start = 0;
        int len = normalized.length();
        for (int i = 0; i <= len; i++) {
            if (i == len || normalized.charAt(i) == ' ') {
                if (i > start) {
                    tokens.add(normalized.substring(start, i));
                }
                start = i + 1;
            }
        }
        return tokens.isEmpty() ? EMPTY_TOKENS : tokens.toArray(new String[0]);
    }

    static boolean isNonFoodCategory(String category, String subCategory) {
        return isNonFoodCategory(category, subCategory, "");
    }

    private static boolean isNonFoodCategory(String category, String subCategory, String qLower) {
        String cat = category == null ? "" : category.toLowerCase(Locale.ROOT).trim();
        String sub = subCategory == null ? "" : subCategory.toLowerCase(Locale.ROOT).trim();
        if ("kitchen".equals(sub) && !qLower.contains("kitchen")) {
            return true;
        }
        String combined = (cat + " " + sub).trim();
        if (combined.isEmpty()) {
            return false;
        }
        for (String phrase : NON_FOOD_CATEGORY_PHRASES) {
            if (combined.contains(phrase) && !queryOverlapsPhrase(qLower, phrase)) {
                return true;
            }
        }
        Set<String> catWords = tokenizeWords(combined);
        for (String word : NON_FOOD_CATEGORY_WORDS) {
            if (catWords.contains(word) && !qLower.contains(word)) {
                return true;
            }
        }
        if (catWords.contains("personal") && !qLower.contains("personal")
                && !qLower.contains("soap") && !qLower.contains("shampoo")
                && !qLower.contains("toothpaste") && !qLower.contains("wash")) {
            return true;
        }
        if (catWords.contains("pet") && !qLower.contains("pet")
                && !qLower.contains("cat") && !qLower.contains("dog")) {
            return true;
        }
        return false;
    }

    private static boolean queryOverlapsPhrase(String qLower, String phrase) {
        if (qLower.isEmpty()) {
            return false;
        }
        if (qLower.contains(phrase)) {
            return true;
        }
        if (phrase.contains("pet") && (qLower.contains("cat") || qLower.contains("dog") || qLower.contains("pet"))) {
            return true;
        }
        if (phrase.contains("baby") && (qLower.contains("baby") || qLower.contains("diaper") || qLower.contains("cerelac"))) {
            return true;
        }
        if (phrase.contains("care") && (qLower.contains("soap") || qLower.contains("shampoo")
                || qLower.contains("toothpaste") || qLower.contains("cleaner") || qLower.contains("wash"))) {
            return true;
        }
        return false;
    }

    static boolean isRelevantGroceryMatch(
            String query, String productName, String category, String subCategory) {
        return isRelevantGroceryMatch(query, normalizeQueryTokens(query), productName, category, subCategory);
    }

    static boolean isRelevantGroceryMatch(
            String query, String[] queryTokens, String productName, String category, String subCategory) {
        if (productName == null || productName.isBlank()) {
            return false;
        }
        String qLower = query == null ? "" : normalizeSpaces(query.toLowerCase(Locale.ROOT));
        if (isNonFoodCategory(category, subCategory, qLower)) {
            return false;
        }

        String nameLower = productName.toLowerCase(Locale.ROOT);
        for (String term : NON_FOOD_TITLE_PHRASES) {
            if (nameLower.contains(term) && !qLower.contains(term) && !isDirectHouseholdQuery(qLower, term)) {
                return false;
            }
        }

        if (queryTokens == null || queryTokens.length == 0) {
            return true;
        }

        Set<String> nameWords = tokenizeWords(nameLower);
        for (String token : queryTokens) {
            if (!matchesQueryToken(nameWords, nameLower, token)) {
                return false;
            }
        }

        Set<String> queryWords = tokenizeWords(qLower);
        return !hasQueryNoiseExclusion(queryWords, nameWords, nameLower);
    }

    private static boolean isDirectHouseholdQuery(String qLower, String nonFoodTerm) {
        if (qLower.isEmpty()) {
            return false;
        }
        if (nonFoodTerm.contains("soap") && qLower.contains("soap")) {
            return true;
        }
        if (nonFoodTerm.contains("cleaner") && qLower.contains("cleaner")) {
            return true;
        }
        if ((nonFoodTerm.contains("cat") || nonFoodTerm.contains("dog") || nonFoodTerm.contains("pet"))
                && (qLower.contains("cat") || qLower.contains("dog") || qLower.contains("pet"))) {
            return true;
        }
        if (nonFoodTerm.contains("paste") && qLower.contains("paste")) {
            return true;
        }
        return nonFoodTerm.contains("wash") && qLower.contains("wash");
    }

    /**
     * Checks whether text contains a parseable positive quantity unit without throwing exceptions.
     */
    static boolean hasParseableUnit(String text) {
        return NormalizedQuantity.tryParse(text) != null;
    }

    static String unescapeHtml(String text) {
        if (text == null || text.indexOf('&') < 0) {
            return text == null ? "" : text;
        }
        return text
                .replace("&amp;", "&")
                .replace("&#039;", "'")
                .replace("&#39;", "'")
                .replace("&#x27;", "'")
                .replace("&quot;", "\"")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&nbsp;", " ");
    }

    static String escapeJson(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        StringBuilder sb = null;
        int len = value.length();
        for (int i = 0; i < len; i++) {
            char c = value.charAt(i);
            String escaped = switch (c) {
                case '\\' -> "\\\\";
                case '"' -> "\\\"";
                case '\n' -> "\\n";
                case '\r' -> "\\r";
                case '\t' -> "\\t";
                default -> c < 0x20 ? String.format("\\u%04x", (int) c) : null;
            };
            if (escaped != null) {
                if (sb == null) {
                    sb = new StringBuilder(len + 8);
                    sb.append(value, 0, i);
                }
                sb.append(escaped);
            } else if (sb != null) {
                sb.append(c);
            }
        }
        return sb != null ? sb.toString() : value;
    }

    static String extractFirstHref(String html, String baseUrl) {
        if (html == null || html.isEmpty()) {
            return "";
        }
        Matcher matcher = HREF_PATTERN.matcher(html);
        if (!matcher.find()) {
            return "";
        }
        String href = unescapeHtml(matcher.group(1).trim());
        if (href.isEmpty() || href.startsWith("javascript:")) {
            return "";
        }
        if (href.startsWith("http://") || href.startsWith("https://")) {
            return href;
        }
        if (baseUrl != null && !baseUrl.isEmpty()) {
            if (href.startsWith("/")) {
                return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) + href : baseUrl + href;
            }
            return baseUrl.endsWith("/") ? baseUrl + href : baseUrl + "/" + href;
        }
        return href;
    }

    private static Set<String> tokenizeWords(String lowerText) {
        String spaced = PAD_WORDS_PATTERN.matcher(lowerText).replaceAll(" ");
        Set<String> words = new HashSet<>();
        int start = 0;
        int len = spaced.length();
        for (int i = 0; i <= len; i++) {
            if (i == len || spaced.charAt(i) == ' ') {
                if (i > start) {
                    words.add(spaced.substring(start, i));
                }
                start = i + 1;
            }
        }
        return words;
    }

    private static boolean matchesQueryToken(Set<String> nameWords, String nameLower, String token) {
        if (token.isEmpty()) {
            return true;
        }
        return switch (token) {
            case "miniket", "minicate", "minikate" ->
                    hasAnyWord(nameWords, "miniket", "minicate", "minikate");
            case "rice", "chal" ->
                    hasAnyWord(nameWords, "rice", "chal", "chawal");
            case "oil", "tel" ->
                    hasAnyWord(nameWords, "oil", "oils", "tel");
            case "soyabean", "soybean" ->
                    hasAnyWord(nameWords, "soyabean", "soybean");
            case "mosur", "moshur", "masoor", "mushur", "moshor" ->
                    hasAnyWord(nameWords, "mosur", "moshur", "masoor", "mushur", "moshor", "lentil", "lentils");
            case "dal", "daal" ->
                    hasAnyWord(nameWords, "dal", "daal", "lentil", "lentils");
            case "lentil", "lentils" ->
                    hasAnyWord(nameWords, "lentil", "lentils", "dal", "daal", "mosur", "moshur", "masoor", "mushur");
            case "egg", "eggs", "dim" ->
                    hasAnyWord(nameWords, "egg", "eggs", "dim");
            case "onion", "peyaj", "piyaj" ->
                    hasAnyWord(nameWords, "onion", "onions", "peyaj", "piyaj");
            case "potato", "alu", "aloo" ->
                    hasAnyWord(nameWords, "potato", "potatoes", "alu", "aloo");
            case "sugar", "chini" ->
                    hasAnyWord(nameWords, "sugar", "chini");
            case "salt", "lobon" ->
                    hasAnyWord(nameWords, "salt", "lobon");
            case "atta", "ata", "flour", "maida", "moyda" ->
                    hasAnyWord(nameWords, "atta", "ata", "flour", "maida", "moyda");
            case "milk", "dudh" ->
                    hasAnyWord(nameWords, "milk", "dudh");
            case "chicken", "murgi" ->
                    hasAnyWord(nameWords, "chicken", "murgi");
            case "broiler", "boiler" ->
                    hasAnyWord(nameWords, "broiler", "boiler");
            case "tea", "cha" ->
                    hasAnyWord(nameWords, "tea", "teas", "teabag", "teabags", "cha");
            case "beef", "goru" ->
                    hasAnyWord(nameWords, "beef", "goru");
            case "fish", "mach" ->
                    hasAnyWord(nameWords, "fish", "mach");
            case "garlic", "roshun" ->
                    hasAnyWord(nameWords, "garlic", "roshun");
            case "ginger", "ada" ->
                    hasAnyWord(nameWords, "ginger", "ada");
            default -> nameWords.contains(token)
                    || nameWords.contains(token + "s")
                    || (token.length() >= 5 && nameLower.contains(token));
        };
    }

    private static boolean hasQueryNoiseExclusion(
            Set<String> queryWords, Set<String> nameWords, String nameLower) {
        if (hasAnyWord(queryWords, "rice") && !hasAnyWord(queryWords, "oil")) {
            if (hasUnrequestedWord(queryWords, nameWords, "oil", "flattened", "puffed", "cerelac")) {
                return true;
            }
        }
        if (hasAnyWord(queryWords, "dal", "mosur", "moshur", "masoor", "mushur", "lentil")) {
            if (hasUnrequestedWord(queryWords, nameWords, "dalmoth", "chanachur", "puri", "ghutni", "chips", "crackers", "cracker")) {
                return true;
            }
        }
        if (hasAnyWord(queryWords, "egg", "eggs")) {
            if (hasUnrequestedWord(queryWords, nameWords, "noodle", "noodles", "spaghetti", "penne", "fusilli", "pasta", "masala", "cake")) {
                return true;
            }
        }
        if (hasAnyWord(queryWords, "milk")) {
            if (hasUnrequestedWord(queryWords, nameWords, "bread", "biscuit", "chocolate", "choc", "mocha", "soap", "lotion")
                    || (nameLower.contains("ice cream") && !queryWords.contains("ice") && !queryWords.contains("cream"))) {
                return true;
            }
        }
        if (hasAnyWord(queryWords, "onion")) {
            if (hasUnrequestedWord(queryWords, nameWords, "chips", "crisps", "crackers", "cracker", "popcorn", "pringles",
                    "kurkure", "alooz", "vinegar", "biscuit", "bis")
                    || (nameLower.contains("pop corn") && !queryWords.contains("pop"))
                    || (nameLower.contains("sour cream") && !queryWords.contains("sour"))) {
                return true;
            }
        }
        if (hasAnyWord(queryWords, "potato")) {
            if (hasUnrequestedWord(queryWords, nameWords, "chips", "crisps", "crackers", "cracker", "pallet", "cerelac",
                    "lays", "pringles", "jackers", "slanty", "fries", "soup", "nuggets", "chop", "ball")) {
                return true;
            }
        }
        if (hasAnyWord(queryWords, "sugar")) {
            if (hasUnrequestedWord(queryWords, nameWords, "stevia", "canderel", "subs", "substitute", "biscuit", "bread",
                    "mints", "yogurt", "sprite", "cola", "pepsi", "coffee", "crackers", "cracker")
                    || (!queryWords.contains("free") && !queryWords.contains("zero") && !queryWords.contains("no")
                    && (nameLower.contains("sugar free")
                    || nameLower.contains("sugar-free")
                    || nameLower.contains("0%sugar")
                    || nameLower.contains("0% sugar")
                    || nameLower.contains("zero sugar")
                    || nameLower.contains("no sugar")
                    || nameLower.contains("zero cal")))
                    || (nameLower.contains("pan masala") && !queryWords.contains("masala"))) {
                return true;
            }
        }
        if (hasAnyWord(queryWords, "salt")) {
            if (hasUnrequestedWord(queryWords, nameWords, "salted", "crackers", "cracker", "popcorn", "biscuit", "pistachio",
                    "almonds", "hilsha", "chips", "eno", "cheese")
                    || (nameLower.contains("fruit salt") && !queryWords.contains("fruit"))
                    || (nameLower.contains("dry fish") && !queryWords.contains("fish"))) {
                return true;
            }
        }
        if (hasAnyWord(queryWords, "atta")) {
            if (hasUnrequestedWord(queryWords, nameWords, "rooti", "rotti", "roti", "paratha", "biscuit")
                    || (nameLower.contains("dry fish") && !queryWords.contains("fish"))) {
                return true;
            }
        }
        if (hasAnyWord(queryWords, "chicken")) {
            if (hasUnrequestedWord(queryWords, nameWords, "egg", "eggs", "noodle", "noodles", "ramen", "soup",
                    "masala", "stock", "cerelac", "frank", "franks", "nuggets", "pops",
                    "burger", "puri", "lollypop", "lollipop", "finger", "strips", "sausage",
                    "sausages", "meatball", "kofta", "kabab", "kebab", "cutlet", "cordon",
                    "samosa", "samusa", "roll", "wings", "partha", "paratha", "mix", "kitten")
                    || (nameLower.contains("meat ball") && !queryWords.contains("meatball") && !queryWords.contains("ball"))) {
                return true;
            }
        }
        if (hasAnyWord(queryWords, "tea")) {
            if (hasUnrequestedWord(queryWords, nameWords, "coffee", "biscuit", "cake")) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasUnrequestedWord(
            Set<String> queryWords, Set<String> nameWords, String... words) {
        for (String w : words) {
            if (nameWords.contains(w) && !queryWords.contains(w)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasAnyWord(Set<String> words, String... targets) {
        for (String w : targets) {
            if (words.contains(w)) {
                return true;
            }
        }
        return false;
    }
}
