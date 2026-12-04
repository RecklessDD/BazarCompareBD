package com.bazaarcompare.exception;

/**
 * Thrown when an online grocery store blocks automated scraping
 * (for example, via HTTP 403/429, Cloudflare challenge, or CAPTCHA).
 */
public class StoreBlockedException extends Exception {
    private static final long serialVersionUID = 1L;
    private final String storeName;
    private final int statusCode;

    public StoreBlockedException(String storeName, int statusCode, String message) {
        super(String.format("[%s] Blocked (HTTP %d): %s", storeName, statusCode, message));
        this.storeName = storeName;
        this.statusCode = statusCode;
    }

    public StoreBlockedException(String storeName, String message, Throwable cause) {
        super(String.format("[%s] Network/access error: %s", storeName, message), cause);
        this.storeName = storeName;
        this.statusCode = -1;
    }

    public String getStoreName() {
        return storeName;
    }

    public int getStatusCode() {
        return statusCode;
    }
}
