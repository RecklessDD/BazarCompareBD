package com.bazaarcompare.scraper;

import com.bazaarcompare.exception.StoreBlockedException;
import com.bazaarcompare.exception.UnitParseException;
import com.bazaarcompare.model.ProductListing;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Template-method base class providing shared HTTP fetching, anti-bot/Cloudflare
 * block detection, and snapshot catalog matching for concrete store scrapers.
 */
public abstract class AbstractGroceryScraper implements GroceryScraper {

    private static final HttpClient SHARED_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final String storeName;
    private final String storeTagline;
    private final double baseDeliveryFee;
    private final double freeDeliveryThreshold;

    protected AbstractGroceryScraper(
            String storeName,
            String storeTagline,
            double baseDeliveryFee,
            double freeDeliveryThreshold) {
        this.storeName = storeName;
        this.storeTagline = storeTagline;
        this.baseDeliveryFee = baseDeliveryFee;
        this.freeDeliveryThreshold = freeDeliveryThreshold;
    }

    @Override
    public String getStoreName() {
        return storeName;
    }

    @Override
    public String getStoreTagline() {
        return storeTagline;
    }

    @Override
    public double getBaseDeliveryFee() {
        return baseDeliveryFee;
    }

    @Override
    public double getFreeDeliveryThreshold() {
        return freeDeliveryThreshold;
    }

    @Override
    public double getDeliveryFee(double storeSubtotal) {
        if (storeSubtotal <= 0) {
            return 0.0;
        }
        if (storeSubtotal >= freeDeliveryThreshold) {
            return 0.0;
        }
        return baseDeliveryFee;
    }

    @Override
    public List<ProductListing> search(String query, boolean liveMode) throws StoreBlockedException {
        if (!liveMode) {
            return getSnapshotListings(query);
        }

        HttpRequest request = buildLiveRequest(query);
        String searchUrl = request.uri().toString();

        try {
            HttpResponse<String> response = SHARED_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            String body = response.body() == null ? "" : response.body();

            if (status == 403 || status == 429 || status == 503) {
                throw new StoreBlockedException(storeName, status, "Platform rejected automated request");
            }
            if (isAntiBotChallenge(body)) {
                throw new StoreBlockedException(storeName, status, "Cloudflare/CAPTCHA challenge page detected");
            }
            if (status >= 400) {
                throw new StoreBlockedException(storeName, status, "Unexpected HTTP error status");
            }

            List<ProductListing> parsed = parseLiveResponse(query, body, searchUrl);
            if (parsed.isEmpty()) {
                throw new StoreBlockedException(
                        storeName,
                        status,
                        "Dynamic JS storefront returned no static product listings");
            }
            return parsed;
        } catch (StoreBlockedException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new StoreBlockedException(storeName, "Live scrape interrupted", e);
        } catch (IOException e) {
            throw new StoreBlockedException(storeName, "Connection failed: " + e.getMessage(), e);
        }
    }

    private boolean isAntiBotChallenge(String body) {
        String lower = body.toLowerCase(Locale.ROOT);
        return lower.contains("cf-browser-verification")
                || lower.contains("just a moment...")
                || lower.contains("attention required! | cloudflare")
                || lower.contains("cf-chl-bypass")
                || lower.contains("g-recaptcha")
                || lower.contains("hcaptcha");
    }

    @Override
    public List<ProductListing> getSnapshotListings(String query) {
        List<ProductListing> all = buildSnapshotCatalog();
        if (query == null || query.isBlank()) {
            return all;
        }
        String[] tokens = query.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<ProductListing> matches = new ArrayList<>();
        for (ProductListing listing : all) {
            String haystack = (listing.getProductName() + " " + listing.getCategoryTag()).toLowerCase(Locale.ROOT);
            boolean allMatch = Arrays.stream(tokens).allMatch(haystack::contains);
            if (allMatch) {
                matches.add(listing);
            }
        }
        return matches;
    }

    protected ProductListing listing(
            String productName,
            String categoryTag,
            String rawPrice,
            String rawQuantity,
            boolean inStock,
            String url) {
        try {
            return new ProductListing(
                    storeName,
                    productName,
                    categoryTag,
                    rawPrice,
                    rawQuantity,
                    inStock,
                    false,
                    url);
        } catch (UnitParseException e) {
            throw new IllegalStateException("Invalid snapshot catalog entry for " + storeName + ": " + productName, e);
        }
    }

    protected HttpRequest buildLiveRequest(String query) {
        String searchUrl = buildSearchUrl(URLEncoder.encode(query.trim(), StandardCharsets.UTF_8));
        return HttpRequest.newBuilder()
                .uri(URI.create(searchUrl))
                .timeout(Duration.ofSeconds(3))
                .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36")
                .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .GET()
                .build();
    }

    protected abstract String buildSearchUrl(String encodedQuery);

    protected abstract List<ProductListing> parseLiveResponse(String query, String body, String searchUrl);

    protected abstract List<ProductListing> buildSnapshotCatalog();
}
