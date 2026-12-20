package com.bazaarcompare.scraper;

import com.bazaarcompare.exception.StoreBlockedException;
import com.bazaarcompare.model.ProductListing;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Template-method base class providing shared live HTTP fetching and anti-bot/Cloudflare
 * block detection for concrete store scrapers.
 */
public abstract class AbstractGroceryScraper implements GroceryScraper {

    protected static final int DEFAULT_TIMEOUT_MILLIS = 4500;
    protected static final Duration DEFAULT_TIMEOUT = Duration.ofMillis(DEFAULT_TIMEOUT_MILLIS);
    protected static final String DEFAULT_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36";

    private static final int ANTIBOT_SCAN_LIMIT = 64 * 1024;
    private static final Map<String, String> DEFAULT_HTML_HEADERS = Map.of(
            "User-Agent", DEFAULT_USER_AGENT,
            "Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8",
            "Accept-Language", "en-US,en;q=0.9"
    );
    private static final Map<String, String> DEFAULT_JSON_HEADERS = Map.of(
            "User-Agent", DEFAULT_USER_AGENT,
            "Content-Type", "application/json",
            "Accept", "application/json",
            "Accept-Language", "en-US,en;q=0.9"
    );

    private static final HttpClient SHARED_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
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
    public List<ProductListing> search(String query) throws StoreBlockedException {
        HttpRequest request = buildLiveRequest(query);
        String searchUrl = request.uri().toString();
        String body = executeLiveRequest(request);
        return parseLiveResponse(query, body, searchUrl);
    }

    /**
     * Executes a live HTTP request using the shared {@link HttpClient} with status and anti-bot checks.
     */
    protected String executeLiveRequest(HttpRequest request) throws StoreBlockedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new StoreBlockedException(storeName, "Live scrape interrupted", new InterruptedException());
        }
        try {
            HttpResponse<String> response = SHARED_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            String rawBody = response.body();
            String body = rawBody == null ? "" : rawBody;

            if (status == 403 || status == 429 || status == 503) {
                throw new StoreBlockedException(storeName, status, "Platform rejected automated request");
            }
            if (isAntiBotChallenge(status, body)) {
                throw new StoreBlockedException(storeName, status, "Cloudflare/CAPTCHA challenge page detected");
            }
            if (status >= 400) {
                throw new StoreBlockedException(storeName, status, "Unexpected HTTP error status");
            }

            return body;
        } catch (StoreBlockedException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new StoreBlockedException(storeName, "Live scrape interrupted", e);
        } catch (IOException e) {
            throw new StoreBlockedException(storeName, "Connection failed: " + e.getMessage(), e);
        }
    }

    protected static Map<String, String> defaultHtmlHeaders() {
        return DEFAULT_HTML_HEADERS;
    }

    protected static Map<String, String> defaultJsonHeaders() {
        return DEFAULT_JSON_HEADERS;
    }

    protected static String encodeUrlQuery(String query) {
        String safe = query == null ? "" : query.trim();
        return URLEncoder.encode(safe, StandardCharsets.UTF_8);
    }

    private static boolean isAntiBotChallenge(int status, String body) {
        if (body == null || body.isEmpty()) {
            return false;
        }
        int len = body.length();
        int idx = 0;
        while (idx < len && Character.isWhitespace(body.charAt(idx))) {
            idx++;
        }
        if (idx >= len) {
            return false;
        }
        char first = body.charAt(idx);
        if (first == '{' || first == '[') {
            return false;
        }

        int scanLimit = Math.min(len, ANTIBOT_SCAN_LIMIT);
        if (containsIgnoreCase(body, scanLimit, "cf-browser-verification")
                || containsIgnoreCase(body, scanLimit, "attention required! | cloudflare")
                || containsIgnoreCase(body, scanLimit, "cf-chl-bypass")
                || containsIgnoreCase(body, scanLimit, "cf_chl_opt")
                || containsIgnoreCase(body, scanLimit, "challenge-platform")) {
            return true;
        }
        if (containsIgnoreCase(body, scanLimit, "just a moment...")
                && (status != 200 || len < 32_768 || containsIgnoreCase(body, scanLimit, "<title>just a moment"))) {
            return true;
        }
        if (containsIgnoreCase(body, scanLimit, "g-recaptcha")
                || containsIgnoreCase(body, scanLimit, "hcaptcha")) {
            if (status != 200) {
                return true;
            }
            return len < 24_576
                    && !containsIgnoreCase(body, scanLimit, "add-to-cart")
                    && !containsIgnoreCase(body, scanLimit, "allproduct");
        }
        return false;
    }

    private static boolean containsIgnoreCase(String haystack, int maxLen, String needleLower) {
        int needleLen = needleLower.length();
        int maxStart = maxLen - needleLen;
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

    protected HttpRequest buildLiveRequest(String query) {
        String searchUrl = buildSearchUrl(encodeUrlQuery(query));
        return HttpRequest.newBuilder()
                .uri(URI.create(searchUrl))
                .timeout(DEFAULT_TIMEOUT)
                .header("User-Agent", DEFAULT_USER_AGENT)
                .header("Accept", DEFAULT_HTML_HEADERS.get("Accept"))
                .header("Accept-Language", DEFAULT_HTML_HEADERS.get("Accept-Language"))
                .GET()
                .build();
    }

    protected abstract String buildSearchUrl(String encodedQuery);

    protected abstract List<ProductListing> parseLiveResponse(String query, String body, String searchUrl);
}
