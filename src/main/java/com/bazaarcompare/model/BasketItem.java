package com.bazaarcompare.model;

import java.util.Objects;

/**
 * Represents a user's desired grocery item, base pack unit, and count in the shopping basket.
 */
public class BasketItem {
    private final String query;
    private final NormalizedQuantity unitQuantity;
    private final int quantityCount;
    private final NormalizedQuantity desiredQuantity;

    public BasketItem(String query, NormalizedQuantity desiredQuantity) {
        this(query, desiredQuantity, 1);
    }

    public BasketItem(String query, NormalizedQuantity unitQuantity, int quantityCount) {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("Item query must not be blank");
        }
        if (quantityCount < 1) {
            throw new IllegalArgumentException("quantityCount must be at least 1: " + quantityCount);
        }
        this.query = query.trim();
        this.unitQuantity = Objects.requireNonNull(unitQuantity, "unitQuantity must not be null");
        this.quantityCount = quantityCount;
        this.desiredQuantity = scaleQuantity(unitQuantity, quantityCount);
    }

    private static NormalizedQuantity scaleQuantity(NormalizedQuantity unitQty, int count) {
        if (count == 1) {
            return unitQty;
        }
        return new NormalizedQuantity(
                count + " x " + unitQty.formatStandard(),
                unitQty.getOriginalAmount() * count,
                unitQty.getUnitType());
    }

    public String getQuery() {
        return query;
    }

    public NormalizedQuantity getUnitQuantity() {
        return unitQuantity;
    }

    public int getQuantityCount() {
        return quantityCount;
    }

    public NormalizedQuantity getDesiredQuantity() {
        return desiredQuantity;
    }

    public BasketItem withQuantityCount(int newCount) {
        return new BasketItem(query, unitQuantity, newCount);
    }

    @Override
    public String toString() {
        return query + " (" + desiredQuantity.formatStandard() + ")";
    }
}
