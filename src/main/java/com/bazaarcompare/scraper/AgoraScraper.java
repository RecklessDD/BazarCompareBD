package com.bazaarcompare.scraper;

import com.bazaarcompare.exception.StoreBlockedException;
import com.bazaarcompare.exception.UnitParseException;
import com.bazaarcompare.model.ProductListing;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scraper for Agora Superstores (agorasuperstores.com).
 */
public class AgoraScraper extends AbstractGroceryScraper {

    private static final String BASE_URL = "https://agorasuperstores.com";
    private static final int MAX_RESULTS = 40;

    private static final Pattern CARD_PATTERN = Pattern.compile(
            "<h5\\s+class=\"allProduct-title\">((?:(?!<h5\\b).)*?)(?=<h5\\s+class=\"allProduct-title\">|$)",
            Pattern.DOTALL);
    private static final Pattern SUBTEXT_PATTERN = Pattern.compile(
            "<p\\s+class=\"allProduct-subtext[^\"]*\"[^>]*>(.*?)</p>",
            Pattern.DOTALL);
    private static final Pattern ADD_TO_CART_BTN_PATTERN = Pattern.compile(
            "<button\\b([^>]*)>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern DATA_PRICE_PATTERN = Pattern.compile(
            "data-price\\s*=\\s*[\"']([^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern IMG_TAG_PATTERN = Pattern.compile("<img\\b([^>]*)>", Pattern.CASE_INSENSITIVE);
    private static final Pattern DATA_SRC_ATTR_PATTERN = Pattern.compile(
            "(?:^|\\s)data-src\\s*=\\s*[\"']([^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DATA_LAZY_SRC_ATTR_PATTERN = Pattern.compile(
            "(?:^|\\s)data-lazy-src\\s*=\\s*[\"']([^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DATA_ORIGINAL_ATTR_PATTERN = Pattern.compile(
            "(?:^|\\s)data-original\\s*=\\s*[\"']([^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SRC_ATTR_PATTERN = Pattern.compile(
            "(?:^|\\s)src\\s*=\\s*[\"']([^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SRCSET_ATTR_PATTERN = Pattern.compile(
            "(?:^|\\s)srcset\\s*=\\s*[\"']([^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern EGG_EXPLICIT_COUNT_PATTERN = Pattern.compile(
            "\\b\\d+\\s*(?:pcs|pc|dozen|doz|hali)\\b");

    public AgoraScraper() {
        super("Agora", "agorasuperstores.com • Live Storefront", 60.0, 1800.0);
    }

    @Override
    protected String buildSearchUrl(String encodedQuery) {
        // Note: Agora expects base64(plainQuery) rather than URL-encoded plain text.
        return BASE_URL + "/search?q=" + encodedQuery + "&location=Dhaka";
    }

    @Override
    protected HttpRequest buildLiveRequest(String query) {
        String safeQuery = query == null ? "" : query.trim();
        String base64Query = Base64.getEncoder().encodeToString(safeQuery.getBytes(StandardCharsets.UTF_8));
        String encodedBase64 = URLEncoder.encode(base64Query, StandardCharsets.UTF_8);
        String searchUrl = buildSearchUrl(encodedBase64);
        return HttpRequest.newBuilder()
                .uri(URI.create(searchUrl))
                .timeout(DEFAULT_TIMEOUT)
                .header("User-Agent", DEFAULT_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
                .GET()
                .build();
    }

    @Override
    public List<ProductListing> search(String query) throws StoreBlockedException {
        List<ProductListing> primary = super.search(query);
        if (!primary.isEmpty()) {
            return primary;
        }
        String simplified = simplifyQueryForAgora(query);
        String safeQuery = query == null ? "" : query.trim();
        if (simplified != null
                && !simplified.equalsIgnoreCase(safeQuery)
                && !Thread.currentThread().isInterrupted()) {
            List<ProductListing> fallback = super.search(simplified);
            boolean keepBroilerMatches = "broiler".equals(simplified);
            String matchTargetQuery = keepBroilerMatches ? simplified : query;
            String[] matchTokens = LiveHtmlParser.normalizeQueryTokens(matchTargetQuery);
            List<ProductListing> filtered = new ArrayList<>();
            for (ProductListing listing : fallback) {
                if (LiveHtmlParser.isRelevantGroceryMatch(
                        matchTargetQuery, matchTokens, listing.getProductName(), null, null)) {
                    try {
                        filtered.add(new ProductListing(
                                listing.getStoreName(),
                                listing.getProductName(),
                                query,
                                listing.getRawPriceText(),
                                listing.getQuantity().getRawText(),
                                listing.isInStock(),
                                listing.getProductUrl(),
                                listing.getImageUrl()));
                    } catch (UnitParseException ignored) {
                        // Keep only valid listings.
                    }
                }
            }
            return filtered;
        }
        return primary;
    }

    private static String simplifyQueryForAgora(String query) {
        if (query == null) {
            return null;
        }
        String lower = query.trim().toLowerCase(Locale.ROOT);
        if ("eggs".equals(lower)) {
            return "egg";
        }
        if (lower.contains("mosur")) {
            return "moshur";
        }
        if (lower.contains("broiler") && lower.contains("chicken")) {
            return "broiler";
        }
        if (lower.endsWith("s") && lower.length() > 4) {
            return lower.substring(0, lower.length() - 1);
        }
        return null;
    }

    @Override
    protected List<ProductListing> parseLiveResponse(String query, String body, String searchUrl) {
        List<ProductListing> results = new ArrayList<>();
        if (body == null || body.isBlank()) {
            return results;
        }
        Matcher cardMatcher = CARD_PATTERN.matcher(body);
        String[] queryTokens = LiveHtmlParser.normalizeQueryTokens(query);
        int lastCardBoundary = 0;

        while (cardMatcher.find() && results.size() < MAX_RESULTS) {
            int cardStart = cardMatcher.start();
            int cardBodyStart = cardMatcher.start(1);
            int lookbackStart = Math.max(lastCardBoundary, cardStart - 1500);

            String rawCardBody = cardMatcher.group(1);
            int cardLimit = Math.min(rawCardBody.length(), 2000);
            int nextVegCard = rawCardBody.indexOf("veg-card");
            if (nextVegCard > 0 && nextVegCard < cardLimit) {
                cardLimit = nextVegCard;
            }
            int nextProductCard = rawCardBody.indexOf("allProduct-card");
            if (nextProductCard > 0 && nextProductCard < cardLimit) {
                cardLimit = nextProductCard;
            }
            int footerIdx = rawCardBody.indexOf("<footer");
            if (footerIdx > 0 && footerIdx < cardLimit) {
                cardLimit = footerIdx;
            }
            String cardBody = rawCardBody.substring(0, cardLimit);

            Matcher btnMatcher = ADD_TO_CART_BTN_PATTERN.matcher(cardBody);
            boolean inStock = false;
            int btnEndInBody = -1;
            while (btnMatcher.find()) {
                String attrs = btnMatcher.group(1);
                if (attrs.contains("add-to-cart") || attrs.contains("allProduct-add-btn")) {
                    inStock = !containsIgnoreCase(attrs, "disabled");
                    btnEndInBody = btnMatcher.end();
                    break;
                }
            }
            // Advance boundary only past THIS card's button/title so the next card's prefix retains its <img>.
            lastCardBoundary = btnEndInBody > 0 ? (cardBodyStart + btnEndInBody) : cardBodyStart;

            Matcher subMatcher = SUBTEXT_PATTERN.matcher(cardBody);
            Matcher priceMatcher = DATA_PRICE_PATTERN.matcher(cardBody);
            if (!subMatcher.find() || !priceMatcher.find()) {
                continue;
            }

            String productName = LiveHtmlParser.normalizeSpaces(LiveHtmlParser.unescapeHtml(subMatcher.group(1)));
            if (!LiveHtmlParser.isRelevantGroceryMatch(query, queryTokens, productName, null, null)) {
                continue;
            }

            String cleanPrice = formatCleanPrice(priceMatcher.group(1).trim());
            if (cleanPrice == null) {
                continue;
            }

            if (inStock && containsIgnoreCase(cardBody, "out of stock")) {
                inStock = false;
            }

            String unitText = resolveUnitText(productName);
            String prefix = body.substring(lookbackStart, cardStart);
            int cardMarker = Math.max(prefix.lastIndexOf("veg-card"), prefix.lastIndexOf("allProduct-card"));
            String cardPrefixScope = cardMarker >= 0 ? prefix.substring(cardMarker) : prefix;
            String imageUrl = extractCardImageUrl(cardPrefixScope);
            if (imageUrl.isEmpty()) {
                String bodyBeforeButton = btnEndInBody > 0 ? cardBody.substring(0, btnEndInBody) : cardBody;
                imageUrl = extractCardImageUrl(bodyBeforeButton);
            }
            String productUrl = LiveHtmlParser.extractFirstHref(cardBody, BASE_URL);
            if (productUrl.isEmpty()) {
                productUrl = LiveHtmlParser.extractFirstHref(cardPrefixScope, BASE_URL);
            }
            if (productUrl.isEmpty()) {
                productUrl = searchUrl;
            }

            try {
                results.add(new ProductListing(
                        getStoreName(),
                        productName,
                        query,
                        cleanPrice,
                        unitText,
                        inStock,
                        productUrl,
                        imageUrl));
            } catch (UnitParseException | IllegalArgumentException ignored) {
                // Skip unparseable cards.
            }
        }
        return results;
    }

    private static String extractCardImageUrl(String scope) {
        if (scope == null || scope.isEmpty()) {
            return "";
        }
        Matcher imgMatcher = IMG_TAG_PATTERN.matcher(scope);
        String fallbackUrl = "";
        while (imgMatcher.find()) {
            String attrs = imgMatcher.group(1);
            String candidate = extractImageUrlFromAttrs(attrs);
            if (candidate.isEmpty()) {
                continue;
            }
            if (attrs.contains("allProduct-image")) {
                return candidate;
            }
            fallbackUrl = candidate;
        }
        return fallbackUrl;
    }

    private static String extractImageUrlFromAttrs(String attrs) {
        String candidate = matchNormalizedImageAttr(DATA_SRC_ATTR_PATTERN, attrs, false);
        if (!candidate.isEmpty()) {
            return candidate;
        }
        candidate = matchNormalizedImageAttr(DATA_LAZY_SRC_ATTR_PATTERN, attrs, false);
        if (!candidate.isEmpty()) {
            return candidate;
        }
        candidate = matchNormalizedImageAttr(DATA_ORIGINAL_ATTR_PATTERN, attrs, false);
        if (!candidate.isEmpty()) {
            return candidate;
        }
        candidate = matchNormalizedImageAttr(SRC_ATTR_PATTERN, attrs, false);
        if (!candidate.isEmpty()) {
            return candidate;
        }
        return matchNormalizedImageAttr(SRCSET_ATTR_PATTERN, attrs, true);
    }

    private static String matchNormalizedImageAttr(Pattern pattern, String attrs, boolean isSrcset) {
        Matcher matcher = pattern.matcher(attrs);
        if (!matcher.find()) {
            return "";
        }
        String raw = LiveHtmlParser.unescapeHtml(matcher.group(1).trim());
        if (isSrcset) {
            raw = extractFirstSrcsetUrl(raw);
        }
        return normalizeAgoraImageUrl(raw);
    }

    private static String extractFirstSrcsetUrl(String srcset) {
        if (srcset.isEmpty()) {
            return "";
        }
        int commaIdx = srcset.indexOf(',');
        String firstEntry = (commaIdx >= 0 ? srcset.substring(0, commaIdx) : srcset).trim();
        int len = firstEntry.length();
        for (int i = 0; i < len; i++) {
            if (Character.isWhitespace(firstEntry.charAt(i))) {
                return firstEntry.substring(0, i);
            }
        }
        return firstEntry;
    }

    private static String normalizeAgoraImageUrl(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        if (containsIgnoreCase(raw, "data:image/") || containsIgnoreCase(raw, "default_img")) {
            return "";
        }
        if (raw.startsWith("http://") || raw.startsWith("https://")) {
            return raw;
        }
        if (raw.startsWith("//")) {
            return "https:" + raw;
        }
        if (raw.startsWith("/")) {
            return BASE_URL + raw;
        }
        return BASE_URL + "/" + raw;
    }

    private static String formatCleanPrice(String rawPriceVal) {
        try {
            double price = Double.parseDouble(rawPriceVal);
            if (price <= 0) {
                return null;
            }
            if (Math.abs(price - Math.rint(price)) < 0.005) {
                return "৳" + Math.round(price);
            }
            return String.format(Locale.ROOT, "৳%.2f", price);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String resolveUnitText(String productName) {
        String lower = productName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(" per kg") || lower.endsWith(" (kg)")) {
            return "1 kg";
        }
        if (lower.endsWith(" per ltr") || lower.endsWith(" (ltr)")) {
            return "1 L";
        }
        if (lower.contains("egg")
                && (lower.contains("/pc") || lower.contains("per pc") || lower.contains("per/pc"))
                && !EGG_EXPLICIT_COUNT_PATTERN.matcher(lower).find()) {
            return "1 pc";
        }

        if (LiveHtmlParser.hasParseableUnit(productName)) {
            return productName;
        }

        if (lower.contains("per/pc") || lower.contains("per pc") || lower.contains("/pc")
                || lower.endsWith(" (pc)") || lower.endsWith(" (pcs)") || lower.endsWith(" pcs")) {
            return "1 pc";
        }
        if (lower.contains("per kg") || lower.contains("per/kg") || lower.contains("loose")
                || lower.endsWith("/kg") || lower.endsWith(" kg")) {
            return "1 kg";
        }
        if (lower.contains("per ltr") || lower.contains("per/ltr")
                || lower.endsWith("/ltr") || lower.endsWith(" ltr")) {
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
        if (lower.contains("dozen")) {
            return "1 dozen";
        }
        if (lower.contains("hali")) {
            return "1 hali";
        }
        if (lower.contains("pack") || lower.contains("combo")) {
            return "1 pack";
        }
        return "1 pc";
    }

    private static boolean containsIgnoreCase(String haystack, String needleLower) {
        int needleLen = needleLower.length();
        int maxStart = haystack.length() - needleLen;
        if (maxStart < 0) {
            return false;
        }
        char firstLower = needleLower.charAt(0);
        char firstUpper = Character.toUpperCase(firstLower);
        for (int i = 0; i <= maxStart; i++) {
            char c = haystack.charAt(i);
            if ((c == firstLower || c == firstUpper)
                    && haystack.regionMatches(true, i, needleLower, 0, needleLen)) {
                return true;
            }
        }
        return false;
    }
}
