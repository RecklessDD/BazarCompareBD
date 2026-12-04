package com.bazaarcompare.exception;

/**
 * Thrown when a requested grocery item is out of stock or unavailable at a store.
 */
public class OutOfStockException extends Exception {
    private static final long serialVersionUID = 1L;
    private final String storeName;
    private final String productName;

    public OutOfStockException(String storeName, String productName) {
        super(String.format("'%s' is currently out of stock or unavailable at %s.", productName, storeName));
        this.storeName = storeName;
        this.productName = productName;
    }

    public String getStoreName() {
        return storeName;
    }

    public String getProductName() {
        return productName;
    }
}
