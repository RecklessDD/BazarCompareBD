package com.bazaarcompare.scraper;

import com.bazaarcompare.exception.StoreBlockedException;
import com.bazaarcompare.exception.UnitParseException;
import com.bazaarcompare.model.NormalizedQuantity;
import com.bazaarcompare.model.ProductListing;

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

    private static final Pattern CARD_PATTERN = Pattern.compile(
            "<h5 class=\"allProduct-title\">(.*?)<button class=\"allProduct-add-btn add-to-cart\"([^>]*)>",
            Pattern.DOTALL);
    private static final Pattern SUBTEXT_PATTERN = Pattern.compile(
            "<p class=\"allProduct-subtext text-muted\"[^>]*>(.*?)</p>",
            Pattern.DOTALL);
    private static final Pattern DATA_PRICE_PATTERN = Pattern.compile("data-price=\"([^\"]+)\"");

    public AgoraScraper() {
        super("Agora", "agorasuperstores.com • Live Storefront", 60.0, 1800.0);
    }

    @Override
    protected String buildSearchUrl(String encodedQuery) {
        // Note: Agora expects base64(plainQuery) rather than URL-encoded text.
        return "https://agorasuperstores.com/search?q=" + encodedQuery + "&location=Dhaka";
    }

    @Override
    protected java.net.http.HttpRequest buildLiveRequest(String query) {
        String base64Query = Base64.getEncoder().encodeToString(query.trim().getBytes(StandardCharsets.UTF_8));
        String searchUrl = buildSearchUrl(base64Query);
        return java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create(searchUrl))
                .timeout(java.time.Duration.ofSeconds(6))
                .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36")
                .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
                .GET()
                .build();
    }

    @Override
    public List<ProductListing> search(String query, boolean liveMode) throws StoreBlockedException {
        if (!liveMode) {
            return super.search(query, false);
        }
        List<ProductListing> primary = super.search(query, true);
        if (!primary.isEmpty()) {
            return primary;
        }
        String simplified = simplifyQueryForAgora(query);
        if (simplified != null && !simplified.equalsIgnoreCase(query.trim())) {
            List<ProductListing> fallback = super.search(simplified, true);
            List<ProductListing> filtered = new ArrayList<>();
            for (ProductListing listing : fallback) {
                if (LiveHtmlParser.isRelevantGroceryMatch(query, listing.getProductName(), null, null)) {
                    try {
                        filtered.add(new ProductListing(
                                listing.getStoreName(),
                                listing.getProductName(),
                                query,
                                listing.getRawPriceText(),
                                listing.getQuantity().getRawText(),
                                listing.isInStock(),
                                true,
                                listing.getProductUrl()));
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
        Matcher cardMatcher = CARD_PATTERN.matcher(body);

        while (cardMatcher.find() && results.size() < 15) {
            String cardBody = cardMatcher.group(1);
            String buttonAttrs = cardMatcher.group(2);

            Matcher subMatcher = SUBTEXT_PATTERN.matcher(cardBody);
            Matcher priceMatcher = DATA_PRICE_PATTERN.matcher(cardBody);
            if (!subMatcher.find() || !priceMatcher.find()) {
                continue;
            }

            String productName = unescapeHtml(subMatcher.group(1).replaceAll("\\s+", " ").trim());
            if (!LiveHtmlParser.isRelevantGroceryMatch(query, productName, null, null)) {
                continue;
            }

            String cleanPrice = formatCleanPrice(priceMatcher.group(1).trim());
            if (cleanPrice == null) {
                continue;
            }
            boolean inStock = !buttonAttrs.toLowerCase(Locale.ROOT).contains("disabled");

            String unitText = resolveUnitText(productName);
            if (unitText == null) {
                continue;
            }

            try {
                results.add(new ProductListing(
                        getStoreName(),
                        productName,
                        query,
                        cleanPrice,
                        unitText,
                        inStock,
                        true,
                        searchUrl));
            } catch (UnitParseException | IllegalArgumentException ignored) {
                // Skip unparseable cards.
            }
        }
        return results;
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
                && !lower.matches(".*\\b\\d+\\s*(?:pcs|dozen|hali)\\b.*")) {
            return "1 pc";
        }

        try {
            NormalizedQuantity.parse(productName);
            return productName;
        } catch (UnitParseException ignored) {
        }

        if (lower.contains("per/pc") || lower.contains("per pc") || lower.contains("/pc")) {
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
        return null;
    }

    private static String unescapeHtml(String text) {
        return text
                .replace("&amp;", "&")
                .replace("&#039;", "'")
                .replace("&quot;", "\"")
                .replace("&lt;", "<")
                .replace("&gt;", ">");
    }

    @Override
    protected List<ProductListing> buildSnapshotCatalog() {
        String url = "https://agorasuperstores.com";
        return List.of(
                listing("Agora Choice Miniket Rice", "rice miniket staple", "Tk 83", "1 kg", true, url),
                listing("Rupchanda Soyabean Oil", "soyabean oil cooking", "Tk 177", "1 Litre", true, url),
                listing("Rupchanda Oil 5L", "soyabean oil cooking", "Tk 875", "5 Litre", true, url),
                listing("Mosur Dal Imported", "mosur dal lentils", "Tk 70", "500 gm", true, url),
                listing("Farm Eggs Brown", "eggs dim farm", "Tk 158", "12 pcs", true, url),
                listing("Pran UHT Milk", "milk dairy pran", "Tk 94", "1 Ltr", true, url),
                listing("Deshi Onion", "onion peyaj vegetable", "Tk 115", "1 kg", true, url),
                listing("Fresh Potato", "potato alu vegetable", "Tk 42", "1 kg", true, url),
                listing("Refined White Sugar", "sugar chini", "Tk 139", "1 kg", true, url),
                listing("ACI Pure Salt", "salt lobon aci", "Tk 42", "1 kg", true, url),
                listing("Teer Whole Wheat Atta", "atta flour teer", "Tk 120", "2 kg", true, url),
                listing("Broiler Chicken", "chicken meat broiler", "Tk 299", "± 1 kg", true, url),
                listing("Ispahani Mirzapore Leaf Tea", "tea cha ispahani", "Tk 208", "400 gm", true, url)
        );
    }
}
