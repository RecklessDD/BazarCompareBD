package com.bazaarcompare.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Complete checkout breakdown produced by a {@code BasketOptimizer} strategy.
 */
public class BasketResult {

    public static class AllocatedLine {
        private final BasketItem requestedItem;
        private final ProductListing chosenListing;
        private final int packsToBuy;
        private final double lineSubtotal;

        public AllocatedLine(
                BasketItem requestedItem,
                ProductListing chosenListing,
                int packsToBuy,
                double lineSubtotal) {
            this.requestedItem = requestedItem;
            this.chosenListing = chosenListing;
            this.packsToBuy = packsToBuy;
            this.lineSubtotal = lineSubtotal;
        }

        public BasketItem getRequestedItem() {
            return requestedItem;
        }

        public ProductListing getChosenListing() {
            return chosenListing;
        }

        public int getPacksToBuy() {
            return packsToBuy;
        }

        public double getLineSubtotal() {
            return lineSubtotal;
        }
    }

    private final String strategyName;
    private final Map<String, List<AllocatedLine>> storeAllocations;
    private final Map<String, Double> storeSubtotals;
    private final Map<String, Double> storeDeliveryFees;
    private final List<String> missingItems;
    private final List<String> warnings;
    private final double itemsTotal;
    private final double deliveryTotal;
    private final double grandTotal;

    public BasketResult(
            String strategyName,
            Map<String, List<AllocatedLine>> storeAllocations,
            Map<String, Double> storeSubtotals,
            Map<String, Double> storeDeliveryFees,
            List<String> missingItems,
            List<String> warnings) {
        this.strategyName = strategyName;
        this.storeAllocations = Collections.unmodifiableMap(new LinkedHashMap<>(storeAllocations));
        this.storeSubtotals = Collections.unmodifiableMap(new LinkedHashMap<>(storeSubtotals));
        this.storeDeliveryFees = Collections.unmodifiableMap(new LinkedHashMap<>(storeDeliveryFees));
        this.missingItems = Collections.unmodifiableList(new ArrayList<>(missingItems));
        this.warnings = Collections.unmodifiableList(new ArrayList<>(warnings));
        this.itemsTotal = storeSubtotals.values().stream().mapToDouble(Double::doubleValue).sum();
        this.deliveryTotal = storeDeliveryFees.values().stream().mapToDouble(Double::doubleValue).sum();
        this.grandTotal = itemsTotal + deliveryTotal;
    }

    public String getStrategyName() {
        return strategyName;
    }

    public Map<String, List<AllocatedLine>> getStoreAllocations() {
        return storeAllocations;
    }

    public Map<String, Double> getStoreSubtotals() {
        return storeSubtotals;
    }

    public Map<String, Double> getStoreDeliveryFees() {
        return storeDeliveryFees;
    }

    public List<String> getMissingItems() {
        return missingItems;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public double getItemsTotal() {
        return itemsTotal;
    }

    public double getDeliveryTotal() {
        return deliveryTotal;
    }

    public double getGrandTotal() {
        return grandTotal;
    }

    public int getStoreCount() {
        return storeAllocations.size();
    }

    public boolean isComplete() {
        return missingItems.isEmpty() && !storeAllocations.isEmpty();
    }

    public List<AllocatedLine> getAllLines() {
        List<AllocatedLine> lines = new ArrayList<>();
        for (List<AllocatedLine> storeLines : storeAllocations.values()) {
            lines.addAll(storeLines);
        }
        return lines;
    }
}
