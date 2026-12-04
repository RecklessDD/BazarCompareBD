package com.bazaarcompare.model;

import java.util.Objects;

/**
 * Represents a user's desired grocery item and target quantity in the shopping basket.
 */
public class BasketItem {
    private final String query;
    private final NormalizedQuantity desiredQuantity;

    public BasketItem(String query, NormalizedQuantity desiredQuantity) {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("Item query must not be blank");
        }
        this.query = query.trim();
        this.desiredQuantity = Objects.requireNonNull(desiredQuantity, "desiredQuantity must not be null");
    }

    public String getQuery() {
        return query;
    }

    public NormalizedQuantity getDesiredQuantity() {
        return desiredQuantity;
    }

    @Override
    public String toString() {
        return query + " (" + desiredQuantity.formatStandard() + ")";
    }
}
