package com.bazaarcompare.optimizer;

import com.bazaarcompare.exception.OutOfStockException;
import com.bazaarcompare.model.BasketItem;
import com.bazaarcompare.model.BasketResult;
import com.bazaarcompare.model.ProductListing;
import com.bazaarcompare.scraper.GroceryScraper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared selection and cost-aggregation helpers used by basket optimization strategies.
 */
final class OptimizerSupport {

    private OptimizerSupport() {
    }

    static ProductListing pickBestInStockListing(
            String storeName,
            BasketItem item,
            Map<String, List<ProductListing>> candidatesByStore) throws OutOfStockException {
        List<ProductListing> candidates = candidatesByStore == null
                ? List.of()
                : candidatesByStore.getOrDefault(storeName, List.of());

        return candidates.stream()
                .filter(ProductListing::isInStock)
                .filter(l -> l.getQuantity().isCompatibleWith(item.getDesiredQuantity()))
                .min(Comparator
                        .comparingDouble((ProductListing l) -> l.calculateFulfillmentCost(item.getDesiredQuantity()))
                        .thenComparingDouble(ProductListing::getNormalizedUnitPrice))
                .orElseThrow(() -> new OutOfStockException(storeName, item.getQuery()));
    }

    static BasketResult buildResult(
            String strategyName,
            Map<String, List<BasketResult.AllocatedLine>> allocations,
            List<String> missingItems,
            List<String> warnings,
            Map<String, GroceryScraper> scrapersByStore) {
        Map<String, Double> subtotals = new LinkedHashMap<>();
        Map<String, Double> deliveryFees = new LinkedHashMap<>();

        for (Map.Entry<String, List<BasketResult.AllocatedLine>> entry : allocations.entrySet()) {
            String store = entry.getKey();
            double subtotal = entry.getValue().stream()
                    .mapToDouble(BasketResult.AllocatedLine::getLineSubtotal)
                    .sum();
            subtotals.put(store, subtotal);
            GroceryScraper scraper = scrapersByStore.get(store);
            double fee = scraper != null ? scraper.getDeliveryFee(subtotal) : 0.0;
            deliveryFees.put(store, fee);
        }

        return new BasketResult(
                strategyName,
                allocations,
                subtotals,
                deliveryFees,
                missingItems,
                warnings);
    }

    static BasketResult emptyResult(String strategyName, List<BasketItem> basketItems) {
        List<String> missing = new ArrayList<>();
        for (BasketItem item : basketItems) {
            missing.add(item.getQuery());
        }
        return new BasketResult(
                strategyName,
                Map.of(),
                Map.of(),
                Map.of(),
                missing,
                List.of("No active stores available to fulfill the basket."));
    }
}
