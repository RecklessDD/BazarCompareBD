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
 * Finds the cheapest checkout when ordering the entire grocery basket from a single store.
 */
public class SingleStoreStrategy implements BasketOptimizer {

    @Override
    public String getStrategyName() {
        return "Single-Store Checkout";
    }

    @Override
    public BasketResult optimize(
            List<BasketItem> basketItems,
            Map<BasketItem, Map<String, List<ProductListing>>> listingsByItem,
            Map<String, GroceryScraper> scrapersByStore) {
        if (basketItems.isEmpty() || scrapersByStore.isEmpty()) {
            return OptimizerSupport.emptyResult(getStrategyName(), basketItems);
        }

        BasketResult bestResult = null;
        int bestFulfilledCount = -1;

        for (String storeName : scrapersByStore.keySet()) {
            Map<String, List<BasketResult.AllocatedLine>> allocations = new LinkedHashMap<>();
            List<BasketResult.AllocatedLine> storeLines = new ArrayList<>();
            List<String> missingItems = new ArrayList<>();
            List<String> warnings = new ArrayList<>();

            for (BasketItem item : basketItems) {
                try {
                    ProductListing chosen = OptimizerSupport.pickBestInStockListing(
                            storeName, item, listingsByItem.get(item));
                    int packs = chosen.packsNeededFor(item.getDesiredQuantity());
                    double lineCost = packs * chosen.getPriceBdt();
                    storeLines.add(new BasketResult.AllocatedLine(item, chosen, packs, lineCost));
                } catch (OutOfStockException e) {
                    missingItems.add(item.getQuery());
                    warnings.add(e.getMessage());
                }
            }

            if (!storeLines.isEmpty()) {
                allocations.put(storeName, storeLines);
            }

            BasketResult candidate = OptimizerSupport.buildResult(
                    getStrategyName(), allocations, missingItems, warnings, scrapersByStore);

            int fulfilled = storeLines.size();
            if (fulfilled > bestFulfilledCount
                    || (fulfilled == bestFulfilledCount
                    && bestResult != null
                    && candidate.getGrandTotal() < bestResult.getGrandTotal())) {
                bestResult = candidate;
                bestFulfilledCount = fulfilled;
            }
        }

        return bestResult != null ? bestResult : OptimizerSupport.emptyResult(getStrategyName(), basketItems);
    }
}
