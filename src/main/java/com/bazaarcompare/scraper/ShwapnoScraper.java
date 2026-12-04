package com.bazaarcompare.scraper;

import com.bazaarcompare.model.ProductListing;

import java.util.List;

/**
 * Scraper for Shwapno (shwapno.com), Bangladesh's largest supermarket chain.
 */
public class ShwapnoScraper extends AbstractGroceryScraper {

    public ShwapnoScraper() {
        super("Shwapno", "shwapno.com • Supermarket Nationwide", 59.0, 1200.0);
    }

    @Override
    protected String buildSearchUrl(String encodedQuery) {
        return "https://www.shwapno.com/search?q=" + encodedQuery;
    }

    @Override
    protected List<ProductListing> parseLiveResponse(String query, String body, String searchUrl) {
        return LiveHtmlParser.extractJsonLdProducts(getStoreName(), query, body, searchUrl);
    }

    @Override
    protected List<ProductListing> buildSnapshotCatalog() {
        String url = "https://www.shwapno.com";
        return List.of(
                listing("Aarong Miniket Rice", "rice miniket staple", "Tk. 81.00", "1 kg", true, url),
                listing("Pran Miniket Rice Bulk", "rice miniket staple", "Tk. 385.00", "5 kg", true, url),
                listing("Rupchanda Soyabean Oil", "soyabean oil cooking", "Tk. 172.00", "1 Litre", true, url),
                listing("Teer Soyabean Oil Jar", "soyabean oil cooking", "Tk. 815.00", "5 Litres", true, url),
                listing("Shwapno Deshi Mosur Dal", "mosur dal lentils", "Tk. 138.00", "1 kg", true, url),
                listing("Farm Brown Eggs", "eggs dim farm", "Tk. 156.00", "1 dozen", true, url),
                listing("Pran UHT Full Cream Milk", "milk dairy pran", "Tk. 92.00", "1 Ltr", true, url),
                listing("Deshi Onion (Net Wt)", "onion peyaj vegetable", "Tk. 112.00", "1 kg", true, url),
                listing("Diamond Potato", "potato alu vegetable", "Tk. 45.00", "1 kg", true, url),
                listing("Teer Refined Sugar", "sugar chini", "Tk. 135.00", "1 kg", true, url),
                listing("ACI Pure Salt", "salt lobon aci", "Tk. 42.00", "1 kg", true, url),
                listing("Teer Atta Family Pack", "atta flour teer", "Tk. 115.00", "2 kg", true, url),
                listing("Fresh Broiler Chicken Dressed", "chicken meat broiler", "Tk. 285.00", "1 kg", true, url),
                listing("Ispahani Mirzapore Tea", "tea cha ispahani", "Tk. 112.00", "200 gm", true, url)
        );
    }
}
