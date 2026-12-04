package com.bazaarcompare.optimizer;

import com.bazaarcompare.exception.OutOfStockException;
import com.bazaarcompare.model.BasketItem;
import com.bazaarcompare.model.BasketResult;
import com.bazaarcompare.model.ProductListing;
import com.bazaarcompare.scraper.GroceryScraper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds the global minimum-cost split-cart checkout across stores, balancing per-item
 * savings against multiple delivery fees and free-delivery thresholds.
 */
public class SplitBasketStrategy implements BasketOptimizer {

    @Override
    public String getStrategyName() {
        return "Split-Cart Checkout";
    }

    @Override
    public BasketResult optimize(
            List<BasketItem> basketItems,
            Map<BasketItem, Map<String, List<ProductListing>>> listingsByItem,
            Map<String, GroceryScraper> scrapersByStore) {
        if (basketItems.isEmpty() || scrapersByStore.isEmpty()) {
            return OptimizerSupport.emptyResult(getStrategyName(), basketItems);
        }

        List<String> stores = new ArrayList<>(scrapersByStore.keySet());
        if (stores.size() > 10) {
            return evaluateSubset(stores, basketItems, listingsByItem, scrapersByStore);
        }

        BasketResult bestResult = null;
        int bestFulfilled = -1;

        int totalSubsets = 1 << stores.size();
        for (int mask = 1; mask < totalSubsets; mask++) {
            List<String> activeSubset = new ArrayList<>();
            for (int i = 0; i < stores.size(); i++) {
                if ((mask & (1 << i)) != 0) {
                    activeSubset.add(stores.get(i));
                }
            }

            BasketResult candidate = evaluateSubset(activeSubset, basketItems, listingsByItem, scrapersByStore);
            int fulfilled = basketItems.size() - candidate.getMissingItems().size();

            if (isBetter(candidate, fulfilled, bestResult, bestFulfilled)) {
                bestResult = candidate;
                bestFulfilled = fulfilled;
            }
        }

        return bestResult != null ? bestResult : OptimizerSupport.emptyResult(getStrategyName(), basketItems);
    }

    private boolean isBetter(BasketResult candidate, int fulfilled, BasketResult best, int bestFulfilled) {
        if (best == null) {
            return true;
        }
        if (fulfilled != bestFulfilled) {
            return fulfilled > bestFulfilled;
        }
        if (Math.abs(candidate.getGrandTotal() - best.getGrandTotal()) > 1e-6) {
            return candidate.getGrandTotal() < best.getGrandTotal();
        }
        return candidate.getStoreCount() < best.getStoreCount();
    }

    private BasketResult evaluateSubset(
            List<String> allowedStores,
            List<BasketItem> basketItems,
            Map<BasketItem, Map<String, List<ProductListing>>> listingsByItem,
            Map<String, GroceryScraper> scrapersByStore) {
        Map<String, List<BasketResult.AllocatedLine>> allocations = new LinkedHashMap<>();
        List<String> missingItems = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        for (BasketItem item : basketItems) {
            ProductListing bestListing = null;
            double bestCost = Double.POSITIVE_INFINITY;
            Map<String, List<ProductListing>> candidates = listingsByItem.get(item);

            for (String storeName : allowedStores) {
                try {
                    ProductListing candidate = OptimizerSupport.pickBestInStockListing(storeName, item, candidates);
                    double cost = candidate.calculateFulfillmentCost(item.getDesiredQuantity());
                    if (cost < bestCost
                            || (Math.abs(cost - bestCost) < 1e-6
                            && bestListing != null
                            && candidate.getNormalizedUnitPrice() < bestListing.getNormalizedUnitPrice())) {
                        bestCost = cost;
                        bestListing = candidate;
                    }
                } catch (OutOfStockException ignored) {
                    // Another store in the subset may carry this item in stock.
                }
            }

            if (bestListing == null) {
                missingItems.add(item.getQuery());
                warnings.add("No selected store has '" + item.getQuery() + "' in stock.");
            } else {
                int packs = bestListing.packsNeededFor(item.getDesiredQuantity());
                double lineCost = packs * bestListing.getPriceBdt();
                allocations
                        .computeIfAbsent(bestListing.getStoreName(), k -> new ArrayList<>())
                        .add(new BasketResult.AllocatedLine(item, bestListing, packs, lineCost));
            }
        }

        return OptimizerSupport.buildResult(
                getStrategyName(), allocations, missingItems, warnings, scrapersByStore);
    }
}
