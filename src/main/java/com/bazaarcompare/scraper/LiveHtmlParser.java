package com.bazaarcompare.scraper;

import com.bazaarcompare.exception.UnitParseException;
import com.bazaarcompare.model.ProductListing;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared best-effort parser and grocery relevance filters for live store responses.
 */
final class LiveHtmlParser {

    private static final Pattern JSON_LD_NAME = Pattern.compile("\"name\"\\s*:\\s*\"([^\"]{3,120})\"");
    private static final Pattern JSON_LD_PRICE = Pattern.compile("\"price\"\\s*:\\s*\"?(\\d+(?:\\.\\d+)?)\"?");
    private static final Pattern JSON_LD_IMAGE = Pattern.compile("\"image\"\\s*:\\s*\"(https?://[^\"]+)\"");

    private static final List<String> NON_FOOD_CATEGORIES = List.of(
            "general merchandise", "house hold", "household", "kitchen ware", "kitchenware",
            "plastic", "personal", "beauty", "cosmetic", "oral care", "hair care",
            "face care", "skin care", "soap", "cleaners", "cleaning", "home care",
            "toiletries", "baby care", "stationery", "electronics", "pet", "diaper", "sanitary"
    );

    private static final List<String> NON_FOOD_TITLE_TERMS = List.of(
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
                Matcher imageMatcher = JSON_LD_IMAGE.matcher(snippet);
                String imageUrl = imageMatcher.find() ? imageMatcher.group(1).trim() : "";
                try {
                    results.add(new ProductListing(
                            storeName,
                            name,
                            query,
                            price,
                            name,
                            !snippet.contains("OutOfStock"),
                            searchUrl,
                            imageUrl));
                } catch (UnitParseException ignored) {
                    // Skip products whose title has no parseable unit when scraping live JSON-LD.
                }
            }
        }
        return results;
    }

    static boolean isNonFoodCategory(String category, String subCategory) {
        String cat = category == null ? "" : category.toLowerCase(Locale.ROOT).trim();
        String sub = subCategory == null ? "" : subCategory.toLowerCase(Locale.ROOT).trim();
        if ("kitchen".equals(sub)) {
            return true;
        }
        String combined = (cat + " " + sub).trim();
        if (combined.isEmpty()) {
            return false;
        }
        for (String term : NON_FOOD_CATEGORIES) {
            if (combined.contains(term)) {
                return true;
            }
        }
        return false;
    }

    static boolean isRelevantGroceryMatch(
            String query, String productName, String category, String subCategory) {
        if (productName == null || productName.isBlank() || isNonFoodCategory(category, subCategory)) {
            return false;
        }

        String qLower = query == null ? "" : query.toLowerCase(Locale.ROOT).trim();
        String nameLower = productName.toLowerCase(Locale.ROOT);
        for (String term : NON_FOOD_TITLE_TERMS) {
            if (nameLower.contains(term) && !qLower.contains(term)) {
                return false;
            }
        }

        if (qLower.isEmpty()) {
            return true;
        }

        String paddedName = padWords(nameLower);
        String paddedQuery = padWords(qLower);

        String[] queryTokens = qLower.split("\\s+");
        for (String token : queryTokens) {
            if (!matchesQueryToken(paddedName, nameLower, token)) {
                return false;
            }
        }

        return !hasQueryNoiseExclusion(paddedQuery, paddedName, nameLower);
    }

    private static String padWords(String text) {
        return " " + text
                .replaceAll("(?<=[a-z])(?=[0-9])|(?<=[0-9])(?=[a-z])|[^a-z0-9]+", " ")
                .trim() + " ";
    }

    private static boolean matchesQueryToken(String paddedName, String nameLower, String token) {
        if (token.isEmpty()) {
            return true;
        }
        return switch (token) {
            case "miniket" -> hasAnyWord(paddedName, "miniket", "minicate", "minikate");
            case "soyabean", "soybean" -> hasAnyWord(paddedName, "soyabean", "soybean");
            case "mosur", "moshur", "masoor", "mushur" ->
                    hasAnyWord(paddedName, "mosur", "moshur", "masoor", "mushur", "lentil", "lentils");
            case "dal" -> hasAnyWord(paddedName, "dal", "lentil", "lentils");
            case "egg", "eggs" -> hasAnyWord(paddedName, "egg", "eggs");
            default -> paddedName.contains(" " + token + " ")
                    || (token.length() >= 5 && nameLower.contains(token));
        };
    }

    private static boolean hasQueryNoiseExclusion(String paddedQuery, String paddedName, String nameLower) {
        if (hasAnyWord(paddedQuery, "rice") && !hasAnyWord(paddedQuery, "oil")) {
            if (hasAnyWord(paddedName, "oil", "flattened", "puffed", "cerelac")) {
                return true;
            }
        }
        if (hasAnyWord(paddedQuery, "dal", "mosur", "moshur", "masoor", "mushur", "lentil")) {
            if (hasAnyWord(paddedName, "dalmoth", "chanachur", "puri", "ghutni", "chips", "crackers")) {
                return true;
            }
        }
        if (hasAnyWord(paddedQuery, "egg", "eggs")) {
            if (hasAnyWord(paddedName, "noodle", "noodles", "spaghetti", "penne", "fusilli", "pasta", "masala", "cake")) {
                return true;
            }
        }
        if (hasAnyWord(paddedQuery, "milk")) {
            if (hasAnyWord(paddedName, "bread", "biscuit", "chocolate", "choc", "mocha", "soap", "lotion")
                    || nameLower.contains("ice cream")) {
                return true;
            }
        }
        if (hasAnyWord(paddedQuery, "onion")) {
            if (hasAnyWord(paddedName, "chips", "crisps", "crackers", "popcorn", "pringles",
                    "kurkure", "alooz", "vinegar", "biscuit", "bis")
                    || nameLower.contains("pop corn")
                    || nameLower.contains("sour cream")) {
                return true;
            }
        }
        if (hasAnyWord(paddedQuery, "potato")) {
            if (hasAnyWord(paddedName, "chips", "crisps", "crackers", "pallet", "cerelac",
                    "lays", "pringles", "jackers", "slanty", "fries", "soup", "nuggets", "chop", "ball")) {
                return true;
            }
        }
        if (hasAnyWord(paddedQuery, "sugar")) {
            if (hasAnyWord(paddedName, "stevia", "canderel", "subs", "substitute", "biscuit", "bread",
                    "mints", "yogurt", "sprite", "cola", "pepsi", "coffee", "crackers")
                    || nameLower.contains("sugar free")
                    || nameLower.contains("sugar-free")
                    || nameLower.contains("0%sugar")
                    || nameLower.contains("0% sugar")
                    || nameLower.contains("zero sugar")
                    || nameLower.contains("no sugar")
                    || nameLower.contains("zero cal")
                    || nameLower.contains("pan masala")) {
                return true;
            }
        }
        if (hasAnyWord(paddedQuery, "salt")) {
            if (hasAnyWord(paddedName, "salted", "crackers", "popcorn", "biscuit", "pistachio",
                    "almonds", "hilsha", "chips", "eno", "cheese")
                    || nameLower.contains("fruit salt")
                    || nameLower.contains("dry fish")) {
                return true;
            }
        }
        if (hasAnyWord(paddedQuery, "atta")) {
            if (hasAnyWord(paddedName, "rooti", "rotti", "roti", "paratha", "biscuit")
                    || nameLower.contains("dry fish")) {
                return true;
            }
        }
        if (hasAnyWord(paddedQuery, "chicken")) {
            if (hasAnyWord(paddedName, "egg", "eggs", "noodle", "noodles", "ramen", "soup",
                    "masala", "stock", "cerelac", "frank", "franks", "nuggets", "pops",
                    "burger", "puri", "lollypop", "lollipop", "finger", "strips", "sausage",
                    "sausages", "meatball", "kofta", "kabab", "kebab", "cutlet", "cordon",
                    "samosa", "samusa", "roll", "wings", "partha", "paratha", "mix", "kitten")
                    || nameLower.contains("meat ball")) {
                return true;
            }
        }
        if (hasAnyWord(paddedQuery, "tea")) {
            if (hasAnyWord(paddedName, "coffee", "biscuit", "cake")) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasAnyWord(String paddedText, String... words) {
        for (String w : words) {
            if (paddedText.contains(" " + w + " ")) {
                return true;
            }
        }
        return false;
    }
}
