package com.bazaarcompare.scraper;

import com.bazaarcompare.model.ProductListing;

import java.util.List;

/**
 * Scraper for Pandamart (foodpanda Bangladesh quick-commerce).
 */
public class PandamartScraper extends AbstractGroceryScraper {

    public PandamartScraper() {
        super("Pandamart", "foodpanda.com.bd • 25-min Quick Commerce", 39.0, 999.0);
    }

    @Override
    protected String buildSearchUrl(String encodedQuery) {
        return "https://www.foodpanda.com.bd/darkstore/search?q=" + encodedQuery;
    }

    @Override
    protected List<ProductListing> parseLiveResponse(String query, String body, String searchUrl) {
        return LiveHtmlParser.extractJsonLdProducts(getStoreName(), query, body, searchUrl);
    }

    @Override
    protected List<ProductListing> buildSnapshotCatalog() {
        String url = "https://www.foodpanda.com.bd";
        return List.of(
                listing("Miniket Boiled Rice", "rice miniket staple", "BDT 84", "1 kg", true, url),
                listing("Rupchanda Soyabean Oil Duo", "soyabean oil cooking", "BDT 178", "2 x 500 ml", true, url),
                listing("Rupchanda Soyabean Oil 5L", "soyabean oil cooking", "BDT 870", "5 Ltr", true, url),
                listing("Mosur Dal Deshi", "mosur dal lentils", "BDT 74", "500g", true, url),
                listing("Farm Fresh Eggs (1 Hali)", "eggs dim farm", "BDT 48", "1 hali", true, url),
                listing("Farm Fresh Eggs Tray", "eggs dim farm", "BDT 144", "12 pcs", true, url),
                listing("Aarong Liquid Milk", "milk dairy aarong", "BDT 98", "1 Ltr", true, url),
                listing("Deshi Onion Pack", "onion peyaj vegetable", "BDT 62", "500gm", true, url),
                listing("Fresh Potato", "potato alu vegetable", "BDT 52", "1 kg", true, url),
                listing("Fresh White Sugar", "sugar chini", "BDT 132", "1 kg", true, url),
                listing("ACI Pure Salt", "salt lobon aci", "BDT 44", "1 kg", true, url),
                listing("Teer Atta Pack", "atta flour teer", "BDT 64", "1 kg", true, url),
                listing("Broiler Chicken Whole", "chicken meat broiler", "BDT 290", "1 kg", false, url),
                listing("Ispahani Mirzapore Tea", "tea cha ispahani", "BDT 225", "400 gm", true, url)
        );
    }
}
