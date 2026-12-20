package com.bazaarcompare.ui;

import com.bazaarcompare.model.ProductListing;
import com.bazaarcompare.model.UnitType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Groups matching store listings conservatively into comparison cards and Foodpanda-style
 * category/similarity shelves, formatting clean BDT prices without merging distinct brands or grades.
 */
public final class ProductGroupingHelper {

    private static final String UNIT_WORDS =
            "(?:kg|kgs|kilo|kilogram|kilograms|gm|gms|g|gram|grams|"
                    + "ml|mls|l|lt|ltr|ltrs|liter|liters|litre|litres|"
                    + "pc|pcs|piece|pieces|pack|packs|pkt|dozen|doz|dz|hali)";

    private static final Pattern PAREN_SIZE_PATTERN = Pattern.compile(
            "(?i)\\(\\s*(?:net\\s*wt\\.?\\s*|approx\\.?\\s*|around\\s*|±\\s*)?"
                    + "\\d+(?:\\.\\d+)?(?:\\s*[xX×*]\\s*\\d+(?:\\.\\d+)?)?\\s*"
                    + UNIT_WORDS + "\\s*\\)"
    );
    private static final Pattern INLINE_TOLERANCE_PAREN = Pattern.compile("\\(\\s*±\\s*\\)");
    private static final Pattern TOLERANCE_PHRASE = Pattern.compile(
            "(?i)(?:±|\\+-|\\+/-)\\s*\\d+(?:\\.\\d+)?\\s*" + UNIT_WORDS + "\\b"
    );
    private static final Pattern MULTIPACK_SIZE_PATTERN = Pattern.compile(
            "(?i)\\b\\d+(?:\\.\\d+)?\\s*[xX×*]\\s*\\d+(?:\\.\\d+)?\\s*" + UNIT_WORDS + "\\b"
    );
    private static final Pattern SINGLE_SIZE_PATTERN = Pattern.compile(
            "(?i)\\b\\d+(?:\\.\\d+)?\\s*" + UNIT_WORDS + "\\b"
    );
    private static final Pattern TRAILING_LABEL_PATTERN = Pattern.compile(
            "(?i)\\b(?:net\\s*wt\\.?|approx\\.?|around)\\b"
    );
    private static final Pattern TRAILING_PUNCT_PATTERN = Pattern.compile("^[\\s\\-–—|,/•:]+|[\\s\\-–—|,/•:]+$");
    private static final Pattern MULTI_SPACE_PATTERN = Pattern.compile("\\s{2,}");
    private static final Pattern NON_ALNUM_PATTERN = Pattern.compile("[^\\p{L}\\p{N}]+");

    private static final Set<String> BRAND_TOKENS = Set.of(
            "aci", "pure", "fresh", "teer", "pran", "aarong", "rupchanda", "bashundhara",
            "radhuni", "muskan", "pusti", "ifad", "shwapno", "chaldal", "meena", "unimart",
            "kazi", "molla", "danish", "olympic", "ispahani", "taaza", "finlay", "seylon",
            "dettol", "lifebuoy", "lux", "dove", "sunsilk", "clear", "pepsodent", "colgate",
            "closeup", "maggi", "knorr", "pepsi", "sprite", "mojo", "mum", "aquafina",
            "kinley", "spa", "marks", "dano", "nido", "diploma", "starship", "goalini",
            "nescafe", "horlicks", "complan", "bournvita", "tang", "chashi", "arpita",
            "savlon", "harpic", "vim", "wheel", "rin", "tide", "ariel", "doodles",
            "cocola", "dekko", "heinz", "kissan", "ahmed", "shezan", "frutika", "acme",
            "meril", "parachute", "kumarika", "dabur", "himalaya", "nivea", "vaseline",
            "ponds", "garnier", "loreal", "tresemme", "pantene", "sensodyne", "saffola",
            "fortune", "borges", "daawat", "nestle", "khaas", "organicbd", "bengal"
    );

    private static final Set<String> FILLER_TOKENS = Set.of(
            "pack", "packs", "pouch", "bottle", "jar", "box", "tin", "can", "sachet",
            "refill", "poly", "bag", "packet", "pkt", "combo", "offer", "save", "super",
            "special", "premium", "original", "classic", "regular", "extra", "new",
            "best", "quality", "family", "economy", "value", "jumbo", "mini", "large",
            "medium", "small", "xl", "xxl", "refined", "vacuum", "fortified", "enriched",
            "natural", "tasty", "delicious", "authentic", "traditional", "bd", "ltd",
            "minute", "minutes", "instant", "plus", "gold", "active", "pro", "stunning"
    );

    private ProductGroupingHelper() {
    }

    public static final class ProductRowData {
        private final ProductListing listing;
        private final String storeName;
        private final String totalPriceText;
        private final String unitPriceText;
        private final boolean inStock;
        private final boolean cheapestRow;

        public ProductRowData(
                ProductListing listing,
                String storeName,
                String totalPriceText,
                String unitPriceText,
                boolean inStock,
                boolean cheapestRow) {
            this.listing = listing;
            this.storeName = storeName;
            this.totalPriceText = totalPriceText;
            this.unitPriceText = unitPriceText;
            this.inStock = inStock;
            this.cheapestRow = cheapestRow;
        }

        public ProductListing getListing() {
            return listing;
        }

        public String getStoreName() {
            return storeName;
        }

        public String getTotalPriceText() {
            return totalPriceText;
        }

        public String getUnitPriceText() {
            return unitPriceText;
        }

        public boolean isInStock() {
            return inStock;
        }

        public boolean isCheapestRow() {
            return cheapestRow;
        }

        public boolean contentsEqual(ProductRowData other) {
            if (other == null) {
                return false;
            }
            return inStock == other.inStock
                    && cheapestRow == other.cheapestRow
                    && storeName.equals(other.storeName)
                    && totalPriceText.equals(other.totalPriceText)
                    && unitPriceText.equals(other.unitPriceText)
                    && listing.getProductName().equals(other.listing.getProductName());
        }
    }

    public static final class ProductGroup {
        private final String groupKey;
        private final String displayTitle;
        private final String headerText;
        private final String rawSummary;
        private final String thumbnailUrl;
        private final boolean mixedSizes;
        private final boolean anyInStock;
        private final double cheapestUnitPrice;
        private final List<ProductRowData> rows;

        public ProductGroup(
                String groupKey,
                String displayTitle,
                String headerText,
                String rawSummary,
                String thumbnailUrl,
                boolean mixedSizes,
                boolean anyInStock,
                double cheapestUnitPrice,
                List<ProductRowData> rows) {
            this.groupKey = groupKey;
            this.displayTitle = displayTitle;
            this.headerText = headerText;
            this.rawSummary = rawSummary;
            this.thumbnailUrl = thumbnailUrl;
            this.mixedSizes = mixedSizes;
            this.anyInStock = anyInStock;
            this.cheapestUnitPrice = cheapestUnitPrice;
            this.rows = rows;
        }

        public String getGroupKey() {
            return groupKey;
        }

        public String getDisplayTitle() {
            return displayTitle;
        }

        public String getHeaderText() {
            return headerText;
        }

        public String getRawSummary() {
            return rawSummary;
        }

        public String getThumbnailUrl() {
            return thumbnailUrl;
        }

        public boolean hasMixedSizes() {
            return mixedSizes;
        }

        public boolean hasAnyInStock() {
            return anyInStock;
        }

        public double getCheapestUnitPrice() {
            return cheapestUnitPrice;
        }

        public List<ProductRowData> getRows() {
            return rows;
        }

        public boolean contentsEqual(ProductGroup other) {
            if (other == null) {
                return false;
            }
            if (anyInStock != other.anyInStock
                    || mixedSizes != other.mixedSizes
                    || rows.size() != other.rows.size()
                    || !headerText.equals(other.headerText)
                    || !rawSummary.equals(other.rawSummary)
                    || !thumbnailUrl.equals(other.thumbnailUrl)) {
                return false;
            }
            for (int i = 0; i < rows.size(); i++) {
                if (!rows.get(i).contentsEqual(other.rows.get(i))) {
                    return false;
                }
            }
            return true;
        }
    }

    private static final class GroupDraft {
        final String key;
        final String title;
        final List<ProductListing> items;
        final String thumbnailUrl;
        final boolean anyInStock;
        final boolean mixedSizes;
        final String commonSize;
        final double cheapestUnitPrice;

        GroupDraft(
                String key,
                String title,
                List<ProductListing> items,
                String thumbnailUrl,
                boolean anyInStock,
                boolean mixedSizes,
                String commonSize,
                double cheapestUnitPrice) {
            this.key = key;
            this.title = title;
            this.items = items;
            this.thumbnailUrl = thumbnailUrl;
            this.anyInStock = anyInStock;
            this.mixedSizes = mixedSizes;
            this.commonSize = commonSize;
            this.cheapestUnitPrice = cheapestUnitPrice;
        }
    }

    public static List<ProductGroup> groupListings(List<ProductListing> listings) {
        if (listings == null || listings.isEmpty()) {
            return List.of();
        }

        Map<String, List<ProductListing>> grouped = new LinkedHashMap<>();
        Map<String, String> titlesByKey = new LinkedHashMap<>();

        for (ProductListing listing : listings) {
            if (listing == null) {
                continue;
            }
            String cleanTitle = cleanProductTitle(listing.getProductName());
            String normalizedNameKey = NON_ALNUM_PATTERN.matcher(cleanTitle.toLowerCase(Locale.ROOT))
                    .replaceAll(" ")
                    .trim();
            if (normalizedNameKey.isEmpty()) {
                normalizedNameKey = listing.getProductName().trim().toLowerCase(Locale.ROOT);
            }
            UnitType.UnitCategory category = listing.getQuantity() != null
                    ? listing.getQuantity().getCategory()
                    : null;
            String categoryKey = category != null ? category.name() : "RAW";
            String groupKey = normalizedNameKey + "|" + categoryKey;

            grouped.computeIfAbsent(groupKey, k -> new ArrayList<>(4)).add(listing);
            titlesByKey.putIfAbsent(groupKey, cleanTitle);
        }

        List<GroupDraft> drafts = new ArrayList<>(grouped.size());
        Comparator<ProductListing> rowComparator = (a, b) -> {
            int stockCmp = Boolean.compare(b.isInStock(), a.isInStock());
            if (stockCmp != 0) {
                return stockCmp;
            }
            return Double.compare(a.getNormalizedUnitPrice(), b.getNormalizedUnitPrice());
        };

        for (Map.Entry<String, List<ProductListing>> entry : grouped.entrySet()) {
            String key = entry.getKey();
            List<ProductListing> groupItems = entry.getValue();
            if (groupItems.size() > 1) {
                groupItems.sort(rowComparator);
            }

            Set<String> sizeLabels = new LinkedHashSet<>();
            boolean anyInStock = false;
            double cheapest = Double.POSITIVE_INFINITY;
            String inStockImageUrl = "";
            String fallbackImageUrl = "";
            for (ProductListing item : groupItems) {
                if (item.getQuantity() != null) {
                    sizeLabels.add(item.getQuantity().formatStandard());
                }
                if (item.isInStock()) {
                    anyInStock = true;
                    cheapest = Math.min(cheapest, item.getNormalizedUnitPrice());
                }
                String img = item.getImageUrl();
                if (img != null && !img.isBlank()) {
                    String trimmedImg = img.trim();
                    if (item.isInStock() && inStockImageUrl.isEmpty()) {
                        inStockImageUrl = trimmedImg;
                    } else if (fallbackImageUrl.isEmpty()) {
                        fallbackImageUrl = trimmedImg;
                    }
                }
            }
            if (!anyInStock && !groupItems.isEmpty()) {
                cheapest = groupItems.get(0).getNormalizedUnitPrice();
            }

            String thumbnailUrl = !inStockImageUrl.isEmpty() ? inStockImageUrl : fallbackImageUrl;
            boolean mixedSizes = sizeLabels.size() > 1;
            String commonSize = sizeLabels.size() == 1 ? sizeLabels.iterator().next() : "";
            drafts.add(new GroupDraft(
                    key,
                    titlesByKey.get(key),
                    groupItems,
                    thumbnailUrl,
                    anyInStock,
                    mixedSizes,
                    commonSize,
                    cheapest));
        }

        drafts.sort((a, b) -> {
            int stockCmp = Boolean.compare(b.anyInStock, a.anyInStock);
            if (stockCmp != 0) {
                return stockCmp;
            }
            return Double.compare(a.cheapestUnitPrice, b.cheapestUnitPrice);
        });

        List<ProductGroup> result = new ArrayList<>(drafts.size());
        for (int g = 0; g < drafts.size(); g++) {
            GroupDraft draft = drafts.get(g);
            String headerText = (!draft.mixedSizes && !draft.commonSize.isEmpty())
                    ? draft.title + " · " + draft.commonSize
                    : draft.title;
            String rawSummary = buildRawSummary(draft.items);

            List<ProductRowData> rows = new ArrayList<>(draft.items.size());
            boolean multiRow = draft.items.size() > 1;
            for (int i = 0; i < draft.items.size(); i++) {
                ProductListing item = draft.items.get(i);
                String totalText = formatBdt(item.getPriceBdt());
                if (draft.mixedSizes && item.getQuantity() != null) {
                    totalText = item.getQuantity().formatStandard() + " · " + totalText;
                }
                boolean inStock = item.isInStock();
                boolean isCheapestRow = inStock && i == 0 && (multiRow || g == 0);
                rows.add(new ProductRowData(
                        item,
                        item.getStoreName(),
                        totalText,
                        formatUnitPrice(item),
                        inStock,
                        isCheapestRow));
            }

            result.add(new ProductGroup(
                    draft.key,
                    draft.title,
                    headerText,
                    rawSummary,
                    draft.thumbnailUrl,
                    draft.mixedSizes,
                    draft.anyInStock,
                    draft.cheapestUnitPrice,
                    Collections.unmodifiableList(rows)));
        }
        return result;
    }

    public static String cleanProductTitle(String rawProductName) {
        if (rawProductName == null || rawProductName.isEmpty()) {
            return "";
        }
        String cleaned = rawProductName;
        if (cleaned.indexOf('±') >= 0) {
            cleaned = INLINE_TOLERANCE_PAREN.matcher(cleaned).replaceAll(" ");
            cleaned = TOLERANCE_PHRASE.matcher(cleaned).replaceAll(" ");
        }
        if (containsDigit(cleaned)) {
            cleaned = PAREN_SIZE_PATTERN.matcher(cleaned).replaceAll(" ");
            cleaned = MULTIPACK_SIZE_PATTERN.matcher(cleaned).replaceAll(" ");
            cleaned = SINGLE_SIZE_PATTERN.matcher(cleaned).replaceAll(" ");
        }
        if (cleaned.indexOf('(') >= 0 || cleaned.indexOf(' ') >= 0) {
            cleaned = TRAILING_LABEL_PATTERN.matcher(cleaned).replaceAll(" ");
        }
        cleaned = MULTI_SPACE_PATTERN.matcher(cleaned).replaceAll(" ");
        cleaned = TRAILING_PUNCT_PATTERN.matcher(cleaned).replaceAll("").trim();
        return cleaned.isEmpty() ? rawProductName.trim() : cleaned;
    }

    private static boolean containsDigit(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '0' && c <= '9') {
                return true;
            }
        }
        return false;
    }

    private static String buildRawSummary(List<ProductListing> listings) {
        StringBuilder sb = new StringBuilder(listings.size() * 48);
        for (int i = 0; i < listings.size(); i++) {
            ProductListing listing = listings.get(i);
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(listing.getStoreName())
                    .append(": ")
                    .append(listing.getProductName());
            if (listing.getQuantity() != null) {
                String std = listing.getQuantity().formatStandard();
                sb.append(" (").append(std);
                String rawQty = listing.getQuantity().getRawText();
                if (!rawQty.isEmpty() && !rawQty.equalsIgnoreCase(std)) {
                    sb.append(", raw: ").append(rawQty);
                }
                sb.append(')');
            }
        }
        return sb.toString();
    }

    /**
     * Formats BDT currency cleanly without trailing ".00" on whole values.
     */
    public static String formatBdt(double amount) {
        long cents = Math.round(amount * 100.0);
        boolean negative = cents < 0;
        if (negative) {
            cents = -cents;
        }
        long whole = cents / 100;
        long frac = cents % 100;
        StringBuilder sb = new StringBuilder(12);
        if (negative) {
            sb.append('-');
        }
        sb.append('৳');
        appendWithCommas(sb, whole);
        if (frac != 0) {
            sb.append('.');
            if (frac < 10) {
                sb.append('0');
            }
            sb.append(frac);
        }
        return sb.toString();
    }

    private static void appendWithCommas(StringBuilder sb, long value) {
        String digits = Long.toString(value);
        int len = digits.length();
        if (len <= 3) {
            sb.append(digits);
            return;
        }
        int firstGroup = len % 3;
        if (firstGroup == 0) {
            firstGroup = 3;
        }
        sb.append(digits, 0, firstGroup);
        for (int i = firstGroup; i < len; i += 3) {
            sb.append(',');
            sb.append(digits, i, i + 3);
        }
    }

    /**
     * Formats normalized per-unit price cleanly as e.g. "৳195/L" or "৳95.50/kg".
     */
    public static String formatUnitPrice(ProductListing listing) {
        if (listing == null || listing.getQuantity() == null) {
            return "—";
        }
        String unitLabel = listing.getQuantity().getUnitType().getStandardPriceUnitLabel();
        return formatBdt(listing.getNormalizedUnitPrice()) + "/" + unitLabel;
    }

    /**
     * Immutable tile data representing one product option inside a horizontal shelf.
     */
    public static final class ProductShelfTile {
        private final ProductListing listing;
        private final String tileKey;
        private final String displayName;
        private final String unitPriceText;
        private final String totalPriceText;
        private final String rawDetail;
        private final String thumbnailUrl;
        private final boolean inStock;
        private final boolean cheapestInShelf;

        public ProductShelfTile(
                ProductListing listing,
                String tileKey,
                String displayName,
                String unitPriceText,
                String totalPriceText,
                String rawDetail,
                String thumbnailUrl,
                boolean inStock,
                boolean cheapestInShelf) {
            this.listing = listing;
            this.tileKey = tileKey;
            this.displayName = displayName;
            this.unitPriceText = unitPriceText;
            this.totalPriceText = totalPriceText;
            this.rawDetail = rawDetail;
            this.thumbnailUrl = thumbnailUrl;
            this.inStock = inStock;
            this.cheapestInShelf = cheapestInShelf;
        }

        public ProductListing getListing() {
            return listing;
        }

        public String getTileKey() {
            return tileKey;
        }

        public String getDisplayName() {
            return displayName;
        }

        public String getUnitPriceText() {
            return unitPriceText;
        }

        public String getTotalPriceText() {
            return totalPriceText;
        }

        public String getRawDetail() {
            return rawDetail;
        }

        public String getThumbnailUrl() {
            return thumbnailUrl;
        }

        public boolean isInStock() {
            return inStock;
        }

        public boolean isCheapestInShelf() {
            return cheapestInShelf;
        }

        public boolean contentsEqual(ProductShelfTile other) {
            if (other == null) {
                return false;
            }
            return inStock == other.inStock
                    && cheapestInShelf == other.cheapestInShelf
                    && tileKey.equals(other.tileKey)
                    && displayName.equals(other.displayName)
                    && unitPriceText.equals(other.unitPriceText)
                    && totalPriceText.equals(other.totalPriceText)
                    && rawDetail.equals(other.rawDetail)
                    && thumbnailUrl.equals(other.thumbnailUrl)
                    && listing.getStoreName().equals(other.listing.getStoreName())
                    && listing.getProductName().equals(other.listing.getProductName());
        }
    }

    /**
     * Immutable horizontal shelf grouping similar products / sub-categories together.
     */
    public static final class ProductShelf {
        private final String shelfKey;
        private final String shelfTitle;
        private final String itemCountText;
        private final double cheapestUnitPrice;
        private final boolean anyInStock;
        private final List<ProductShelfTile> tiles;

        public ProductShelf(
                String shelfKey,
                String shelfTitle,
                String itemCountText,
                double cheapestUnitPrice,
                boolean anyInStock,
                List<ProductShelfTile> tiles) {
            this.shelfKey = shelfKey;
            this.shelfTitle = shelfTitle;
            this.itemCountText = itemCountText;
            this.cheapestUnitPrice = cheapestUnitPrice;
            this.anyInStock = anyInStock;
            this.tiles = tiles;
        }

        public String getShelfKey() {
            return shelfKey;
        }

        public String getShelfTitle() {
            return shelfTitle;
        }

        public String getItemCountText() {
            return itemCountText;
        }

        public double getCheapestUnitPrice() {
            return cheapestUnitPrice;
        }

        public boolean hasAnyInStock() {
            return anyInStock;
        }

        public List<ProductShelfTile> getTiles() {
            return tiles;
        }

        public boolean contentsEqual(ProductShelf other) {
            if (other == null) {
                return false;
            }
            if (anyInStock != other.anyInStock
                    || Double.compare(cheapestUnitPrice, other.cheapestUnitPrice) != 0
                    || tiles.size() != other.tiles.size()
                    || !shelfKey.equals(other.shelfKey)
                    || !shelfTitle.equals(other.shelfTitle)
                    || !itemCountText.equals(other.itemCountText)) {
                return false;
            }
            for (int i = 0; i < tiles.size(); i++) {
                if (!tiles.get(i).contentsEqual(other.tiles.get(i))) {
                    return false;
                }
            }
            return true;
        }
    }

    private static final class ShelfClassification {
        final String key;
        final String title;

        ShelfClassification(String key, String title) {
            this.key = key;
            this.title = title;
        }
    }

    private static final class ShelfEntry {
        final ProductListing listing;
        final String cleanTitle;

        ShelfEntry(ProductListing listing, String cleanTitle) {
            this.listing = listing;
            this.cleanTitle = cleanTitle;
        }
    }

    private static final class ShelfBucket {
        final String key;
        String title;
        final boolean isMoreTail;
        final List<ShelfEntry> items = new ArrayList<>(4);
        boolean anyInStock;
        double cheapestUnitPrice = Double.POSITIVE_INFINITY;

        ShelfBucket(String key, String title, boolean isMoreTail) {
            this.key = key;
            this.title = title;
            this.isMoreTail = isMoreTail;
        }
    }

    private static final class TokenizedTitle {
        final List<String> tokens;
        final Set<String> tokenSet;
        final String padded;

        TokenizedTitle(List<String> tokens, Set<String> tokenSet, String padded) {
            this.tokens = tokens;
            this.tokenSet = tokenSet;
            this.padded = padded;
        }
    }

    /**
     * Groups listings into Foodpanda-style category/similarity horizontal shelves.
     * Precomputes all display strings in O(n log n) time.
     */
    public static List<ProductShelf> groupIntoShelves(List<ProductListing> listings, String searchQuery) {
        if (listings == null || listings.isEmpty()) {
            return List.of();
        }

        Set<String> queryTokens = tokenizeTitle(searchQuery == null ? "" : searchQuery).tokenSet;
        Map<String, ShelfBucket> buckets = new LinkedHashMap<>();

        for (ProductListing listing : listings) {
            if (listing == null) {
                continue;
            }
            String cleanTitle = cleanProductTitle(listing.getProductName());
            UnitType.UnitCategory category = listing.getQuantity() != null
                    ? listing.getQuantity().getCategory()
                    : null;
            String categoryKey = category != null ? category.name() : "RAW";

            ShelfClassification cls = classifyShelf(cleanTitle, category, categoryKey, queryTokens);
            ShelfBucket bucket = buckets.get(cls.key);
            if (bucket == null) {
                bucket = new ShelfBucket(cls.key, cls.title, false);
                buckets.put(cls.key, bucket);
            } else if (cls.title.length() < bucket.title.length()) {
                bucket.title = cls.title;
            }
            bucket.items.add(new ShelfEntry(listing, cleanTitle));
        }

        List<ShelfBucket> finalBuckets = new ArrayList<>(buckets.size());
        List<ShelfBucket> singletons = new ArrayList<>();
        for (ShelfBucket bucket : buckets.values()) {
            if (bucket.items.size() == 1) {
                singletons.add(bucket);
            } else {
                finalBuckets.add(bucket);
            }
        }

        if (singletons.size() >= 2) {
            ShelfBucket moreBucket = buildMoreTailBucket(searchQuery, singletons);
            finalBuckets.add(moreBucket);
        } else if (singletons.size() == 1) {
            finalBuckets.add(singletons.get(0));
        }

        Comparator<ShelfEntry> tileComparator = (a, b) -> {
            int stockCmp = Boolean.compare(b.listing.isInStock(), a.listing.isInStock());
            if (stockCmp != 0) {
                return stockCmp;
            }
            int unitCmp = Double.compare(
                    a.listing.getNormalizedUnitPrice(), b.listing.getNormalizedUnitPrice());
            if (unitCmp != 0) {
                return unitCmp;
            }
            int priceCmp = Double.compare(a.listing.getPriceBdt(), b.listing.getPriceBdt());
            if (priceCmp != 0) {
                return priceCmp;
            }
            int storeCmp = a.listing.getStoreName().compareToIgnoreCase(b.listing.getStoreName());
            if (storeCmp != 0) {
                return storeCmp;
            }
            return a.listing.getProductName().compareToIgnoreCase(b.listing.getProductName());
        };

        for (ShelfBucket bucket : finalBuckets) {
            if (bucket.items.size() > 1) {
                bucket.items.sort(tileComparator);
            }
            boolean anyInStock = false;
            double cheapest = Double.POSITIVE_INFINITY;
            for (ShelfEntry entry : bucket.items) {
                if (entry.listing.isInStock()) {
                    anyInStock = true;
                    cheapest = Math.min(cheapest, entry.listing.getNormalizedUnitPrice());
                }
            }
            if (!anyInStock && !bucket.items.isEmpty()) {
                cheapest = bucket.items.get(0).listing.getNormalizedUnitPrice();
            }
            bucket.anyInStock = anyInStock;
            bucket.cheapestUnitPrice = cheapest;
        }

        finalBuckets.sort((a, b) -> {
            int stockCmp = Boolean.compare(b.anyInStock, a.anyInStock);
            if (stockCmp != 0) {
                return stockCmp;
            }
            int tailCmp = Boolean.compare(a.isMoreTail, b.isMoreTail);
            if (tailCmp != 0) {
                return tailCmp;
            }
            int priceCmp = Double.compare(a.cheapestUnitPrice, b.cheapestUnitPrice);
            if (priceCmp != 0) {
                return priceCmp;
            }
            return a.title.compareToIgnoreCase(b.title);
        });

        Map<String, Integer> seenTileKeys = new HashMap<>(listings.size() * 2);
        List<ProductShelf> result = new ArrayList<>(finalBuckets.size());

        for (ShelfBucket bucket : finalBuckets) {
            List<ProductShelfTile> tiles = new ArrayList<>(bucket.items.size());
            for (int i = 0; i < bucket.items.size(); i++) {
                ShelfEntry entry = bucket.items.get(i);
                ProductListing item = entry.listing;
                String cleanTitle = entry.cleanTitle;
                String sizeLabel = item.getQuantity() != null ? item.getQuantity().formatStandard() : "";
                String displayName = !sizeLabel.isEmpty() ? cleanTitle + " · " + sizeLabel : cleanTitle;
                String unitPriceText = formatUnitPrice(item);
                String totalPriceText = formatBdt(item.getPriceBdt());
                String rawDetail = buildTileRawDetail(item);
                String img = item.getImageUrl();
                String thumbnailUrl = img != null ? img.trim() : "";
                boolean inStock = item.isInStock();
                boolean cheapestInShelf = inStock && i == 0;
                String tileKey = uniqueTileKey(item, sizeLabel, seenTileKeys);

                tiles.add(new ProductShelfTile(
                        item,
                        tileKey,
                        displayName,
                        unitPriceText,
                        totalPriceText,
                        rawDetail,
                        thumbnailUrl,
                        inStock,
                        cheapestInShelf));
            }
            String countText = tiles.size() == 1 ? "1 option" : tiles.size() + " options";
            result.add(new ProductShelf(
                    bucket.key,
                    bucket.title,
                    countText,
                    bucket.cheapestUnitPrice,
                    bucket.anyInStock,
                    Collections.unmodifiableList(tiles)));
        }

        return result;
    }

    private static ShelfBucket buildMoreTailBucket(String searchQuery, List<ShelfBucket> singletons) {
        String trimmedQuery = searchQuery == null ? "" : searchQuery.trim();
        String title;
        String key;
        if (trimmedQuery.isEmpty()) {
            title = "Other options";
            key = "more:other";
        } else {
            List<String> qTokens = tokenizeTitle(trimmedQuery).tokens;
            String normalizedQuery = qTokens.isEmpty() ? "other" : String.join("_", qTokens);
            title = "More " + toTitleCase(trimmedQuery);
            key = "more:" + normalizedQuery;
        }
        ShelfBucket moreBucket = new ShelfBucket(key, title, true);
        for (ShelfBucket singleton : singletons) {
            moreBucket.items.addAll(singleton.items);
        }
        return moreBucket;
    }

    private static ShelfClassification classifyShelf(
            String cleanTitle,
            UnitType.UnitCategory category,
            String categoryKey,
            Set<String> queryTokens) {
        TokenizedTitle tt = tokenizeTitle(cleanTitle);
        String padded = tt.padded;
        List<String> tokens = tt.tokens;
        Set<String> tokenSet = tt.tokenSet;

        // 1. Eggs (checked before Chicken so "Chicken Eggs" never lands in Chicken meat)
        if (hasAnyWord(tokenSet, "egg", "eggs", "dim")
                && !hasAnyWord(tokenSet, "eggplant", "begun", "noodle", "noodles", "pasta",
                "mayo", "mayonnaise", "cake", "biscuit", "biscuits", "bun", "bread",
                "custard", "shampoo")) {
            if (hasAnyWord(tokenSet, "duck", "hash", "hasher")) {
                return new ShelfClassification("cat:eggs_duck|" + categoryKey, "Duck Eggs");
            }
            if (hasAnyWord(tokenSet, "quail", "koyel", "koel")) {
                return new ShelfClassification("cat:eggs_quail|" + categoryKey, "Quail Eggs");
            }
            if (hasAnyWord(tokenSet, "deshi", "desi", "organic", "gramer", "native")
                    || hasPhrase(padded, "free range")) {
                return new ShelfClassification("cat:eggs_deshi|" + categoryKey, "Organic / Deshi Eggs");
            }
            return new ShelfClassification("cat:eggs_chicken|" + categoryKey, "Chicken Eggs");
        }

        // 2. Edible Oils (checked before Rice so "Rice Bran Oil" lands in Oil)
        if (hasAnyWord(tokenSet, "oil", "tel")
                && !hasAnyWord(tokenSet, "hair", "massage", "baby", "essential", "engine",
                "motor", "lamp", "sardine", "tuna", "mackerel", "pickle", "achar")) {
            if (hasAnyWord(tokenSet, "soyabean", "soybean", "soya")) {
                return new ShelfClassification("cat:oil_soyabean|" + categoryKey, "Soyabean Oil");
            }
            if (hasAnyWord(tokenSet, "mustard", "sorisha", "shorisha", "sarisha")) {
                return new ShelfClassification("cat:oil_mustard|" + categoryKey, "Mustard Oil");
            }
            if (hasPhrase(padded, "rice bran") || hasWord(tokenSet, "bran")) {
                return new ShelfClassification("cat:oil_rice_bran|" + categoryKey, "Rice Bran Oil");
            }
            if (hasAnyWord(tokenSet, "sunflower", "surjomukhi")) {
                return new ShelfClassification("cat:oil_sunflower|" + categoryKey, "Sunflower Oil");
            }
            if (hasWord(tokenSet, "olive")) {
                return new ShelfClassification("cat:oil_olive|" + categoryKey, "Olive Oil");
            }
            if (hasWord(tokenSet, "coconut")) {
                return new ShelfClassification("cat:oil_coconut|" + categoryKey, "Coconut Oil");
            }
            if (hasWord(tokenSet, "canola")) {
                return new ShelfClassification("cat:oil_canola|" + categoryKey, "Canola Oil");
            }
            if (hasWord(tokenSet, "palm")) {
                return new ShelfClassification("cat:oil_palm|" + categoryKey, "Palm Oil");
            }
            if (hasAnyWord(tokenSet, "sesame", "til")) {
                return new ShelfClassification("cat:oil_sesame|" + categoryKey, "Sesame Oil");
            }
        }

        // 3. Dal / Lentils
        if (hasAnyWord(tokenSet, "dal", "daal", "dahl", "lentil", "lentils",
                "moshur", "masoor", "masur", "mosur", "kheshari", "khesari",
                "mashkalai", "maskalai")
                && !hasAnyWord(tokenSet, "biscuit", "chanachur", "bhujia", "snack", "chips",
                "papad", "puri", "paratha", "samosa", "mix", "masala", "paste")) {
            if (hasAnyWord(tokenSet, "moshur", "masoor", "masur", "mosur")
                    || hasPhrase(padded, "red lentil")) {
                if (hasAnyWord(tokenSet, "deshi", "desi", "local")) {
                    return new ShelfClassification("cat:dal_moshur_deshi|" + categoryKey, "Deshi Moshur Dal");
                }
                if (hasAnyWord(tokenSet, "loose", "khola", "open")) {
                    return new ShelfClassification("cat:dal_moshur_loose|" + categoryKey, "Loose Moshur Dal");
                }
                if (hasAnyWord(tokenSet, "packaged", "packet", "pkt", "pouch", "poly", "bag")
                        || containsAnyToken(tokens, BRAND_TOKENS)) {
                    return new ShelfClassification("cat:dal_moshur_packaged|" + categoryKey, "Packaged Moshur Dal");
                }
                return new ShelfClassification("cat:dal_moshur_loose|" + categoryKey, "Loose Moshur Dal");
            }
            if (hasAnyWord(tokenSet, "mug", "moong", "mung")) {
                return new ShelfClassification("cat:dal_mug|" + categoryKey, "Mug Dal");
            }
            if (hasAnyWord(tokenSet, "chola", "boot", "chana", "chickpea", "chickpeas")) {
                return new ShelfClassification("cat:dal_chola|" + categoryKey, "Chola / Boot Dal");
            }
            if (hasAnyWord(tokenSet, "kheshari", "khesari")) {
                return new ShelfClassification("cat:dal_kheshari|" + categoryKey, "Kheshari Dal");
            }
            if (hasAnyWord(tokenSet, "mashkalai", "maskalai", "kalai")) {
                return new ShelfClassification("cat:dal_mashkalai|" + categoryKey, "Mashkalai Dal");
            }
            if (hasAnyWord(tokenSet, "anchor", "motor", "matar")) {
                return new ShelfClassification("cat:dal_anchor|" + categoryKey, "Anchor / Motor Dal");
            }
        }

        // 4. Rice
        boolean looksLikeRice = hasAnyWord(tokenSet, "rice", "chal", "chaal",
                "miniket", "minicate", "minikate", "chinigura", "chinigora",
                "nazirshail", "najirshail", "basmati", "bashmati", "basmoti", "atap", "atop")
                || hasPhrase(padded, "chini gura")
                || hasPhrase(padded, "nazir shail")
                || hasPhrase(padded, "najir shail")
                || ((hasAnyWord(tokenSet, "kalijira", "kalijeera", "kalojira") || hasPhrase(padded, "kalo jira"))
                && (hasAnyWord(tokenSet, "rice", "chal", "chaal", "polao", "pulao")
                || containsAnyWord(queryTokens, "rice", "chal", "chaal", "polao", "pulao")));
        if (looksLikeRice
                && !hasAnyWord(tokenSet, "flour", "atta", "powder", "puffed", "muri", "chira",
                "flattened", "flake", "flakes", "cake", "cracker", "crackers", "vinegar",
                "noodle", "noodles", "milk", "bran", "oil", "kheer", "payesh", "firni",
                "khichuri", "biriyani", "biryani")) {
            if (hasAnyWord(tokenSet, "miniket", "minicate", "minikate")) {
                return new ShelfClassification("cat:rice_miniket|" + categoryKey, "Miniket Rice");
            }
            if (hasAnyWord(tokenSet, "chinigura", "chinigora") || hasPhrase(padded, "chini gura")) {
                return new ShelfClassification("cat:rice_chinigura|" + categoryKey, "Chinigura Rice");
            }
            if (hasAnyWord(tokenSet, "nazirshail", "najirshail")
                    || hasPhrase(padded, "nazir shail")
                    || hasPhrase(padded, "najir shail")) {
                return new ShelfClassification("cat:rice_nazirshail|" + categoryKey, "Nazirshail Rice");
            }
            if (hasAnyWord(tokenSet, "basmati", "bashmati", "basmoti")) {
                return new ShelfClassification("cat:rice_basmati|" + categoryKey, "Basmati Rice");
            }
            if (hasAnyWord(tokenSet, "kalijira", "kalijeera", "kalojira") || hasPhrase(padded, "kalo jira")) {
                return new ShelfClassification("cat:rice_kalijira|" + categoryKey, "Kalijira Rice");
            }
            if (hasAnyWord(tokenSet, "atap", "atop", "boiled", "siddho", "shiddho", "parboiled")) {
                return new ShelfClassification("cat:rice_atap_boiled|" + categoryKey, "Atap / Boiled Rice");
            }
        }

        // 5. Onion & Core Produce
        if (!hasAnyWord(tokenSet, "powder", "paste", "flakes", "fried", "crispy", "chips",
                "crisps", "cracker", "crackers", "fries", "pickle", "achar", "sauce",
                "bread", "ale", "tea", "candy", "soup", "noodle", "noodles", "masala",
                "seasoning", "oil", "spring")) {
            if (hasAnyWord(tokenSet, "onion", "onions", "peyaj", "piaj", "piyaj")) {
                if (hasAnyWord(tokenSet, "imported", "indian", "egyptian", "pakistani",
                        "chinese", "turkish", "burma", "myanmar")) {
                    return new ShelfClassification("cat:produce_onion_imported|" + categoryKey, "Imported Onion");
                }
                return new ShelfClassification("cat:produce_onion_deshi|" + categoryKey, "Deshi Onion");
            }
            if (hasAnyWord(tokenSet, "garlic", "roshun", "rasun")) {
                return new ShelfClassification("cat:produce_garlic|" + categoryKey, "Garlic");
            }
            if (hasAnyWord(tokenSet, "ginger", "ada")) {
                return new ShelfClassification("cat:produce_ginger|" + categoryKey, "Ginger");
            }
            if (hasAnyWord(tokenSet, "potato", "potatoes", "alu", "aloo")
                    && !hasWord(tokenSet, "sweet")) {
                return new ShelfClassification("cat:produce_potato|" + categoryKey, "Potato");
            }
        }

        // 6. Chicken / Meat
        if (hasAnyWord(tokenSet, "chicken", "murgi", "morgi")
                && !hasAnyWord(tokenSet, "nugget", "nuggets", "sausage", "sausages", "burger",
                "patty", "patties", "meatball", "meatballs", "soup", "noodle", "noodles",
                "stock", "cube", "cubes", "masala", "pickle", "sandwich", "roll",
                "samosa", "shawarma", "lollipop", "popcorn", "strip", "strips",
                "fingers", "biryani", "biriyani", "cat", "dog", "feed")) {
            if (hasAnyWord(tokenSet, "breast", "thigh", "drumstick", "drumsticks", "wing",
                    "wings", "leg", "legs", "keema", "mince", "minced", "fillet",
                    "boneless", "cut", "cuts", "gizzard", "liver", "neck")) {
                return new ShelfClassification("cat:meat_chicken_cuts|" + categoryKey, "Chicken Cuts");
            }
            if (hasWord(tokenSet, "sonali")) {
                return new ShelfClassification("cat:meat_chicken_sonali|" + categoryKey, "Sonali Chicken");
            }
            if (hasAnyWord(tokenSet, "deshi", "desi", "cock", "local")) {
                return new ShelfClassification("cat:meat_chicken_deshi|" + categoryKey, "Deshi Chicken");
            }
            return new ShelfClassification("cat:meat_chicken_broiler|" + categoryKey, "Broiler Chicken");
        }

        // 7. Milk / Dairy
        if (hasAnyWord(tokenSet, "ghee", "butter")
                && !hasAnyWord(tokenSet, "peanut", "almond", "cashew", "cocoa", "shea",
                "body", "lotion", "cream", "bun", "biscuit", "biscuits", "cookie",
                "cookies", "cracker", "crackers", "popcorn", "chicken", "garlic",
                "toffee", "scotch", "butterscotch")) {
            return new ShelfClassification("cat:dairy_ghee_butter|" + categoryKey, "Ghee & Butter");
        }
        if (hasAnyWord(tokenSet, "yogurt", "yoghurt", "doi", "dahi", "curd")
                && !hasAnyWord(tokenSet, "soap", "face", "hair", "mask", "shampoo", "cream", "scrub")) {
            return new ShelfClassification("cat:dairy_yogurt|" + categoryKey, "Yogurt / Doi");
        }
        if (hasAnyWord(tokenSet, "milk", "dudh", "milkmaid", "uht", "pasteurized")
                && !hasAnyWord(tokenSet, "coconut", "almond", "soy", "soya", "oat", "cadbury",
                "silk", "bar", "soap", "lotion", "body", "face", "shower", "cleanser",
                "shampoo", "tea", "coffee", "cake", "rusk", "biscuit", "biscuits",
                "bread", "candy", "wafer")) {
            if (hasAnyWord(tokenSet, "condensed", "evaporated", "creamer", "milkmaid")) {
                return new ShelfClassification("cat:dairy_condensed_milk|" + categoryKey, "Condensed Milk");
            }
            if (hasAnyWord(tokenSet, "powder", "powdered")) {
                return new ShelfClassification("cat:dairy_milk_powder|" + categoryKey, "Milk Powder");
            }
            if (hasAnyWord(tokenSet, "flavoured", "flavored", "lacchi", "lassi", "milkshake")
                    || (category == UnitType.UnitCategory.VOLUME
                    && hasAnyWord(tokenSet, "chocolate", "strawberry", "mango", "banana",
                    "vanilla", "badam", "rose", "malai", "elaichi"))) {
                return new ShelfClassification("cat:dairy_flavoured_milk|" + categoryKey, "Flavoured Milk");
            }
            if ((category == UnitType.UnitCategory.VOLUME
                    || hasAnyWord(tokenSet, "uht", "liquid", "pasteurized", "toned"))
                    && !hasWord(tokenSet, "chocolate")) {
                return new ShelfClassification("cat:dairy_liquid_milk|" + categoryKey, "Liquid / UHT Milk");
            }
        }

        // 8. General fallback stem
        return buildFallbackClassification(cleanTitle, tokens, categoryKey);
    }

    private static ShelfClassification buildFallbackClassification(
            String cleanTitle,
            List<String> tokens,
            String categoryKey) {
        if (tokens.isEmpty()) {
            String rawLower = cleanTitle.trim().toLowerCase(Locale.ROOT);
            String key = "stem:" + (rawLower.isEmpty() ? "unknown" : rawLower) + "|" + categoryKey;
            String title = cleanTitle.isEmpty() ? "Other Item" : cleanTitle;
            return new ShelfClassification(key, title);
        }

        List<String> core = new ArrayList<>(tokens.size());
        for (String token : tokens) {
            if (isAllDigits(token) || BRAND_TOKENS.contains(token) || FILLER_TOKENS.contains(token)) {
                continue;
            }
            core.add(token);
        }
        if (core.isEmpty()) {
            for (String token : tokens) {
                if (!isAllDigits(token)) {
                    core.add(token);
                }
            }
        }
        if (core.isEmpty()) {
            core.addAll(tokens);
        }

        int start = core.size() > 2 ? core.size() - 2 : 0;
        StringBuilder keySb = new StringBuilder(32);
        StringBuilder titleSb = new StringBuilder(32);
        for (int i = start; i < core.size(); i++) {
            String tok = core.get(i);
            if (i > start) {
                keySb.append('_');
                titleSb.append(' ');
            }
            keySb.append(stemToken(tok));
            appendCapitalizedWord(titleSb, tok);
        }
        return new ShelfClassification(
                "stem:" + keySb + "|" + categoryKey,
                titleSb.toString());
    }

    private static TokenizedTitle tokenizeTitle(String text) {
        if (text == null || text.isEmpty()) {
            return new TokenizedTitle(List.of(), Set.of(), " ");
        }
        List<String> tokens = new ArrayList<>(8);
        Set<String> tokenSet = new HashSet<>(12);
        StringBuilder padded = new StringBuilder(text.length() + 2);
        padded.append(' ');
        StringBuilder current = new StringBuilder(16);

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                current.append(Character.toLowerCase(c));
            } else if (current.length() > 0) {
                String tok = current.toString();
                tokens.add(tok);
                tokenSet.add(tok);
                padded.append(tok).append(' ');
                current.setLength(0);
            }
        }
        if (current.length() > 0) {
            String tok = current.toString();
            tokens.add(tok);
            tokenSet.add(tok);
            padded.append(tok).append(' ');
        }
        return new TokenizedTitle(tokens, tokenSet, padded.toString());
    }

    private static boolean hasWord(Set<String> tokenSet, String word) {
        return tokenSet.contains(word);
    }

    private static boolean hasPhrase(String padded, String phrase) {
        return padded.contains(" " + phrase + " ");
    }

    private static boolean hasAnyWord(Set<String> tokenSet, String... words) {
        for (String w : words) {
            if (tokenSet.contains(w)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAnyToken(List<String> tokens, Set<String> set) {
        for (String tok : tokens) {
            if (set.contains(tok)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAnyWord(Set<String> tokens, String... words) {
        for (String w : words) {
            if (tokens.contains(w)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAllDigits(String token) {
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return !token.isEmpty();
    }

    private static String stemToken(String token) {
        int len = token.length();
        if (len > 4 && token.endsWith("oes")) {
            return token.substring(0, len - 2);
        }
        if (len > 4 && token.endsWith("s")
                && !token.endsWith("ss")
                && !token.endsWith("us")
                && !token.endsWith("is")) {
            return token.substring(0, len - 1);
        }
        return token;
    }

    private static String toTitleCase(String text) {
        StringBuilder sb = new StringBuilder(text.length());
        boolean startOfWord = true;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) {
                if (sb.length() > 0 && sb.charAt(sb.length() - 1) != ' ') {
                    sb.append(' ');
                }
                startOfWord = true;
            } else if (startOfWord) {
                sb.append(Character.toUpperCase(c));
                startOfWord = false;
            } else {
                sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString().trim();
    }

    private static void appendCapitalizedWord(StringBuilder sb, String word) {
        if (word.isEmpty()) {
            return;
        }
        sb.append(Character.toUpperCase(word.charAt(0)));
        if (word.length() > 1) {
            sb.append(word, 1, word.length());
        }
    }

    private static String buildTileRawDetail(ProductListing listing) {
        StringBuilder sb = new StringBuilder(64);
        sb.append(listing.getStoreName())
                .append(": ")
                .append(listing.getProductName());
        if (listing.getQuantity() != null) {
            String std = listing.getQuantity().formatStandard();
            sb.append(" (").append(std);
            String rawQty = listing.getQuantity().getRawText();
            if (!rawQty.isEmpty() && !rawQty.equalsIgnoreCase(std)) {
                sb.append(", raw: ").append(rawQty);
            }
            sb.append(')');
        }
        return sb.toString();
    }

    private static String uniqueTileKey(
            ProductListing listing,
            String sizeLabel,
            Map<String, Integer> seenTileKeys) {
        String baseKey = listing.getStoreName()
                + "|" + listing.getProductName()
                + "|" + sizeLabel
                + "|" + listing.getProductUrl();
        Integer prevCount = seenTileKeys.get(baseKey);
        if (prevCount == null) {
            seenTileKeys.put(baseKey, 1);
            return baseKey;
        }
        int nextCount = prevCount + 1;
        seenTileKeys.put(baseKey, nextCount);
        return baseKey + "#" + nextCount;
    }
}
