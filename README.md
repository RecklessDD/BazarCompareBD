# BazaarCompare BD

Local Online Grocery Price & Basket Optimizer — a modern dark-slate Java Swing + FlatLaf desktop application (`FlatDarkLaf`, pure JDK 17+/25 + `lib/flatlaf-3.8.jar`) built around OOP principles for CSE 215.

## Features
- **5 Live Bangladeshi Grocery Scrapers**:
  - Parallel `HttpClient` scraping across Chaldal, Shwapno, Pandamart (foodpanda), Meena Bazar, and Agora with anti-bot/Cloudflare/HTTP error detection (`StoreBlockedException`), per-basket store block caching, and distinct `LIVE`, `NOT_FOUND`, and `BLOCKED` statuses.
- **Unit & Currency Normalization**:
  - Parses `500 gm`, `1.5 Kg`, `2 x 500 ml`, `60*8g`, `1 Ltr`, `1 hali` (4 pcs), `1 dozen` (12 pcs), per-piece egg annotations (`65g/pc 12pcs`), and tolerance strings (`± 50 gm 5 kg`, `14(±)1gm`, `± 1 kg`).
  - Parses local currency formats (`৳ 85`, `Tk. 1,250.50`, `BDT 720`, `৳82/-`) into comparable normalized unit prices (`৳/kg`, `৳/L`, `৳/pc`).
- **Strategy-Pattern Basket Optimizer**:
  - `SingleStoreStrategy`: Cheapest single-store checkout respecting stock availability and free-delivery thresholds.
  - `SplitBasketStrategy`: Exact subset optimizer balancing per-item savings against multiple delivery fees.
- **Modern Dark-Slate 2-Column Dashboard (`FlatDarkLaf`)**:
  - **Top Bar**: Search input with FlatLaf placeholder, store filter (`All` or individual store), editable **Filter by Quantity** presets (`250 gm`, `500 gm`, `1 kg`, `5 kg`, `1 L`, `1 hali`, `1 dozen`, or custom `NormalizedQuantity`), pill buttons (`Search`, `Reset`, `Clear Cache`, `Live / Snapshot` session replay toggle), live 12-hour clock (`hh:mm:ss a`), and `image_cache/: N imgs` indicator.
  - **Left Column (70%)**: 3-card KPI strip (`Lowest Unit Rate`, `Top Value Store`, `Basket Savings`), quick-search chips for 12 staple groceries, and the live price comparison table featuring asynchronous 48x48 thumbnails (`ProductImageLoader` with `ImageIO` PNG/JPEG, `python3` Pillow WebP conversion, and persistent `image_cache/` disk caching), color-coded store pills (`StoreBadgeRenderer`), stock pills (`StockBadgeRenderer`), `★` cheapest in-stock row highlight, and interactive `+ Basket` action buttons (`ActionButtonRenderer` / `ActionButtonEditor`).
  - **Right Column (30%)**: **Smart Basket Optimizer** card with `Split Cheapest Stores` vs `Single Store Checkout` strategy toggle, quick add-item form and presets (`Monthly Bazaar`, `Small Basket`, `Optimize`, `Clear`), scrollable basket & store-allocation table with `×` remove buttons, availability/delivery alerts, and a cost summary (`Items Subtotal`, `Delivery Fees`, `Estimated Savings`, `Grand Total`).
  - **Footer**: Live pill badges for `LIVE`, `NOT_FOUND`, and `BLOCKED` per store.

## Live Scraper Status
All 5 platforms query live public storefront endpoints directly (with an optional UI-layer `Snapshot` replay toggle for frozen session results):

| Store | Live Endpoint | Image Format | Delivery Fee | Free Delivery Above |
|---|---|---|---|---|
| **Chaldal** | `POST https://catalog.chaldal.com/searchPersonalized` (JSON) | PNG / JPEG (`eggyolk.chaldal.com`) | ৳49 | ৳1,500 |
| **Shwapno** | `GET https://www.shwapno.com/api/search` (JSON) | WebP (`cloudfront.net`) | ৳59 | ৳1,200 |
| **Pandamart** | `POST https://bd.fd-api.com/graphql` (GraphQL) | JPEG (`foodpanda.dhmedia.io`) | ৳39 | ৳999 |
| **Meena Bazar** | `POST https://mbonlineapi.com/api/front/search/product` (JSON) | WebP (`s3-ap-southeast-1.amazonaws.com`) | ৳50 | ৳1,500 |
| **Agora** | `GET https://agorasuperstores.com/search?q=<base64>&location=Dhaka` (HTML) | PNG (`blob.core.windows.net`) | ৳60 | ৳1,800 |

> **Note**: Live endpoints are queried directly without bypassing Cloudflare/CAPTCHA gates; if an upstream store blocks or rate-limits requests (`403`/`429`/`503` or challenge HTML), `StoreBlockedException` is surfaced as `BLOCKED`, while 2xx responses with zero matching products report `NOT_FOUND`. WebP thumbnails from Shwapno and Meena Bazar are decoded using `python3` + Pillow when available on `PATH`, falling back cleanly to a placeholder icon if unavailable. Decoded 48x48 PNG thumbnails are persisted permanently in `image_cache/` (`<sha256>.png`) across days and restarts for instant cache hits (and can be purged anytime via the **Clear Cache** pill button).

## Project Structure
```text
lib/
└── flatlaf-3.8.jar
src/main/java/com/bazaarcompare/
├── Main.java
├── model/
│   ├── UnitType.java
│   ├── NormalizedQuantity.java
│   ├── ProductListing.java
│   ├── BasketItem.java
│   └── BasketResult.java
├── exception/
│   ├── StoreBlockedException.java
│   ├── UnitParseException.java
│   └── OutOfStockException.java
├── scraper/
│   ├── GroceryScraper.java
│   ├── AbstractGroceryScraper.java
│   ├── LiveHtmlParser.java
│   ├── ChaldalScraper.java
│   ├── ShwapnoScraper.java
│   ├── PandamartScraper.java
│   ├── MeenaBazarScraper.java
│   └── AgoraScraper.java
├── optimizer/
│   ├── BasketOptimizer.java
│   ├── OptimizerSupport.java
│   ├── SingleStoreStrategy.java
│   └── SplitBasketStrategy.java
├── service/
│   └── ComparisonEngine.java
└── ui/
    ├── Theme.java
    ├── UiComponents.java
    ├── ProductImageLoader.java
    └── BazaarCompareFrame.java
```

## Compile, Test, and Run
```bash
# Compile main sources and tests with FlatLaf on the classpath
mkdir -p out
javac -Xlint:all -Werror -cp "lib/*" -d out $(find src/main/java src/test/java -name "*.java")

# Run assertion-based tests
java -ea -cp "lib/*:out" com.bazaarcompare.BazaarCompareTest

# Run desktop GUI (FlatDarkLaf dark-slate dashboard)
java -cp "lib/*:out" com.bazaarcompare.Main
# or: ./run.sh

# Run live CLI demo
java -cp "lib/*:out" com.bazaarcompare.Main --cli
# or: ./run.sh --cli
```
