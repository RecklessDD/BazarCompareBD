package com.bazaarcompare.model;

import com.bazaarcompare.exception.UnitParseException;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Represents a single grocery product listing scraped live from a Bangladeshi store.
 */
public class ProductListing {

    private static final Pattern PRICE_PATTERN = Pattern.compile("(\\d[\\d,]*(?:\\.\\d+)?)");

    private final String storeName;
    private final String productName;
    private final String categoryTag;
    private final String rawPriceText;
    private final double priceBdt;
    private final NormalizedQuantity quantity;
    private final boolean inStock;
    private final boolean liveScraped;
    private final String productUrl;
    private final String imageUrl;
    private final LocalDateTime fetchedAt;

    public ProductListing(
            String storeName,
            String productName,
            String categoryTag,
            String rawPriceText,
            String rawQuantityText,
            boolean inStock,
            String productUrl,
            String imageUrl) throws UnitParseException {
        this(storeName, productName, categoryTag, rawPriceText, rawQuantityText,
                inStock, true, productUrl, imageUrl);
    }

    public ProductListing(
            String storeName,
            String productName,
            String categoryTag,
            String rawPriceText,
            String rawQuantityText,
            boolean inStock,
            boolean liveScraped,
            String productUrl) throws UnitParseException {
        this(storeName, productName, categoryTag, rawPriceText, rawQuantityText,
                inStock, liveScraped, productUrl, "");
    }

    public ProductListing(
            String storeName,
            String productName,
            String categoryTag,
            String rawPriceText,
            String rawQuantityText,
            boolean inStock,
            boolean liveScraped,
            String productUrl,
            String imageUrl) throws UnitParseException {
        this.storeName = Objects.requireNonNull(storeName, "storeName must not be null");
        this.productName = Objects.requireNonNull(productName, "productName must not be null");
        this.categoryTag = categoryTag == null ? "" : categoryTag;
        this.rawPriceText = rawPriceText == null ? "" : rawPriceText.trim();
        this.priceBdt = parsePriceBdt(this.rawPriceText);
        this.quantity = NormalizedQuantity.parse(rawQuantityText);
        this.inStock = inStock;
        this.liveScraped = liveScraped;
        this.productUrl = productUrl == null ? "" : productUrl.trim();
        this.imageUrl = imageUrl == null ? "" : imageUrl.trim();
        this.fetchedAt = LocalDateTime.now();
    }

    /**
     * Parses messy local currency formats such as "৳ 85", "Tk. 1,250.50", "BDT 720", or "85/-".
     */
    public static double parsePriceBdt(String rawPrice) {
        if (rawPrice == null || rawPrice.isBlank()) {
            throw new IllegalArgumentException("Empty price string");
        }
        Matcher matcher = PRICE_PATTERN.matcher(rawPrice);
        if (!matcher.find()) {
            throw new IllegalArgumentException("Unable to parse BDT price from: " + rawPrice);
        }
        String numeric = matcher.group(1).replace(",", "");
        double parsed = Double.parseDouble(numeric);
        if (parsed <= 0) {
            throw new IllegalArgumentException("Price must be positive: " + rawPrice);
        }
        return parsed;
    }

    public double getNormalizedUnitPrice() {
        return quantity.calculateUnitPrice(priceBdt);
    }

    public String getNormalizedUnitLabel() {
        return "৳/" + quantity.getUnitType().getStandardPriceUnitLabel();
    }

    public int packsNeededFor(NormalizedQuantity desiredQuantity) {
        return quantity.packsNeededFor(desiredQuantity);
    }

    public double calculateFulfillmentCost(NormalizedQuantity desiredQuantity) {
        return packsNeededFor(desiredQuantity) * priceBdt;
    }

    public String getStoreName() {
        return storeName;
    }

    public String getProductName() {
        return productName;
    }

    public String getCategoryTag() {
        return categoryTag;
    }

    public String getRawPriceText() {
        return rawPriceText;
    }

    public double getPriceBdt() {
        return priceBdt;
    }

    public NormalizedQuantity getQuantity() {
        return quantity;
    }

    public boolean isInStock() {
        return inStock;
    }

    public boolean isLiveScraped() {
        return liveScraped;
    }

    public String getProductUrl() {
        return productUrl;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public LocalDateTime getFetchedAt() {
        return fetchedAt;
    }

    @Override
    public String toString() {
        return String.format(
                "%s | %s (%s) — ৳%.2f (৳%.2f/%s) [%s]",
                storeName,
                productName,
                quantity.formatStandard(),
                priceBdt,
                getNormalizedUnitPrice(),
                quantity.getUnitType().getStandardPriceUnitLabel(),
                inStock ? "In Stock" : "Out of Stock");
    }
}
