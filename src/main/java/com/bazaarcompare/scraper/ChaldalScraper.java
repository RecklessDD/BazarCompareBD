package com.bazaarcompare.scraper;

import com.bazaarcompare.model.ProductListing;

import java.util.List;

/**
 * Scraper for Chaldal (chaldal.com), Bangladesh's flagship online grocery platform.
 */
public class ChaldalScraper extends AbstractGroceryScraper {

    public ChaldalScraper() {
        super("Chaldal", "chaldal.com • Express Dhaka Delivery", 49.0, 1500.0);
    }

    @Override
    protected String buildSearchUrl(String encodedQuery) {
        return "https://chaldal.com/search/" + encodedQuery;
    }

    @Override
    protected List<ProductListing> parseLiveResponse(String query, String body, String searchUrl) {
        return LiveHtmlParser.extractJsonLdProducts(getStoreName(), query, body, searchUrl);
    }

    @Override
    protected List<ProductListing> buildSnapshotCatalog() {
        String url = "https://chaldal.com";
        return List.of(
                listing("Chaldal Premium Miniket Rice", "rice miniket staple", "৳ 72", "1 kg", true, url),
                listing("Chaldal Premium Miniket Rice (5kg Bag)", "rice miniket staple", "৳ 345", "5 kg", true, url),
                listing("Rupchanda Fortified Soyabean Oil", "soyabean oil cooking", "৳ 175", "1 Ltr", true, url),
                listing("Rupchanda Soyabean Oil Jar", "soyabean oil cooking", "৳ 860", "5 Ltr", true, url),
                listing("Deshi Mosur Dal (Red Lentils)", "mosur dal lentils", "৳ 72", "500 gm", true, url),
                listing("Chicken Eggs (Farm Lal Dim)", "eggs dim farm", "৳ 152", "12 pcs", true, url),
                listing("Aarong Dairy UHT Liquid Milk", "milk dairy aarong", "৳ 95", "1 Ltr", true, url),
                listing("Deshi Onion (Peyaj)", "onion peyaj vegetable", "৳ 58", "500 gm", true, url),
                listing("Regular Potato (Gol Alu)", "potato alu vegetable", "৳ 48", "1 kg", true, url),
                listing("Fresh Refined Sugar (Chini)", "sugar chini", "৳ 138", "1 kg", true, url),
                listing("ACI Pure Vacuum Salt", "salt lobon aci", "৳ 40", "1 kg", true, url),
                listing("Teer Whole Wheat Atta", "atta flour teer", "৳ 122", "2 kg", true, url),
                listing("Broiler Chicken Skinless", "chicken meat broiler", "৳ 295", "1 kg", true, url),
                listing("Ispahani Mirzapore Best Leaf Tea", "tea cha ispahani", "৳ 215", "400 gm", true, url)
        );
    }
}
