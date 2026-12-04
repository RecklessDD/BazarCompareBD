package com.bazaarcompare.optimizer;

import com.bazaarcompare.model.BasketItem;
import com.bazaarcompare.model.BasketResult;
import com.bazaarcompare.model.ProductListing;
import com.bazaarcompare.scraper.GroceryScraper;

import java.util.List;
import java.util.Map;

/**
 * Strategy interface for optimizing a grocery shopping basket across Bangladeshi stores.
 */
public interface BasketOptimizer {

    String getStrategyName();

    /**
     * Computes an optimal checkout plan for the requested basket.
     *
     * @param basketItems     requested grocery items and target quantities
     * @param listingsByItem  mapping of each {@link BasketItem} to storeName -> candidate listings
     * @param scrapersByStore mapping of storeName -> {@link GroceryScraper} for delivery fee rules
     * @return optimized {@link BasketResult}
     */
    BasketResult optimize(
            List<BasketItem> basketItems,
            Map<BasketItem, Map<String, List<ProductListing>>> listingsByItem,
            Map<String, GroceryScraper> scrapersByStore);
}
