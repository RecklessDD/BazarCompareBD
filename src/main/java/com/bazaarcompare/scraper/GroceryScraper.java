package com.bazaarcompare.scraper;

import com.bazaarcompare.exception.StoreBlockedException;
import com.bazaarcompare.model.ProductListing;

import java.util.List;

/**
 * Common contract for Bangladeshi online grocery platform scrapers.
 */
public interface GroceryScraper {

    String getStoreName();

    String getStoreTagline();

    /**
     * Delivery fee in BDT for a given store subtotal.
     * Stores may waive delivery fees above {@link #getFreeDeliveryThreshold()}.
     */
    double getDeliveryFee(double storeSubtotal);

    /**
     * Base delivery fee before free-delivery waiver.
     */
    double getBaseDeliveryFee();

    /**
     * Minimum order subtotal in BDT for free delivery, or Double.POSITIVE_INFINITY if never free.
     */
    double getFreeDeliveryThreshold();

    /**
     * Searches this store for products matching {@code query}.
     *
     * @param query    product search keyword (e.g. "Miniket Rice", "Soyabean Oil")
     * @param liveMode when true, attempts a live HTTP fetch and throws {@link StoreBlockedException}
     *                 if the platform blocks scraping or requires JS/CAPTCHA
     * @return matching product listings
     */
    List<ProductListing> search(String query, boolean liveMode) throws StoreBlockedException;

    /**
     * Returns curated local snapshot listings for offline/demo mode or blocked-store fallback.
     */
    List<ProductListing> getSnapshotListings(String query);
}
