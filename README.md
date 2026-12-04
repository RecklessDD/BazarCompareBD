# BazaarCompare BD

Local Online Grocery Price & Basket Optimizer — a Java Swing desktop application (zero external JAR dependencies, pure JDK 17+/25) built around OOP principles for CSE 215.

## Features
- **5 Bangladeshi Platform Scrapers (All Live-Capable + Offline Snapshot)**:
  - Parallel `HttpClient` scraping across all 5 stores with anti-bot/Cloudflare/HTTP error detection (`StoreBlockedException`), per-basket store block caching, and instant Demo Snapshot fallback.
- **Messy Data Normalization**:
  - Parses `500 gm`, `1.5 Kg`, `2 x 500 ml`, `60*8g`, `1 Ltr`, `1 hali` (4 pcs), `1 dozen` (12 pcs), per-piece egg annotations (`65g/pc 12pcs`), and tolerance strings (`± 50 gm 5 kg`, `14(±)1gm`, `± 1 kg`).
  - Parses local currency formats (`৳ 85`, `Tk. 1,250.50`, `BDT 720`, `৳82/-`) into comparable normalized unit prices (`৳/kg`, `৳/L`, `৳/pc`).
- **Strategy-Pattern Basket Optimizer**:
  - `SingleStoreStrategy`: Cheapest single-store checkout respecting stock availability and free-delivery thresholds.
  - `SplitBasketStrategy`: Exact subset optimizer balancing per-item savings against multiple delivery fees.
- **Interactive Desktop UI (`Swing`)**:
  1. Price Search & Unit Normalizer (highlights cheapest in-stock unit price and distinguishes Live Web vs Snapshot rows)
  2. Basket Optimizer (Single-Store vs. Split-Cart comparison, itemized receipt, and availability/block alerts)
  3. Messy Data & Exception Lab (`UnitParseException`, `OutOfStockException`, `StoreBlockedException`)
  - Live footer status badges for `LIVE`, `SNAPSHOT`, `NOT_FOUND`, `BLOCKED_FALLBACK`, and `BLOCKED` per store.

## Live Scraper Status
All 5 platforms support **Demo Snapshot (Offline)**, **Live Web + Snapshot Fallback**, and **Strict Live Web** modes:

| Store | Live Endpoint | Delivery Fee | Free Delivery Above |
|---|---|---|---|
| **Chaldal** | `POST https://catalog.chaldal.com/searchPersonalized` (JSON) | ৳49 | ৳1,500 |
| **Shwapno** | `GET https://www.shwapno.com/api/search` (JSON) | ৳59 | ৳1,200 |
| **Pandamart** | `POST https://bd.fd-api.com/graphql` (GraphQL) | ৳39 | ৳999 |
| **Meena Bazar** | `POST https://mbonlineapi.com/api/front/search/product` (JSON) | ৳50 | ৳1,500 |
| **Agora** | `GET https://agorasuperstores.com/search?q=<base64>&location=Dhaka` (HTML) | ৳60 | ৳1,800 |

> **Note**: Live endpoints are queried directly without bypassing Cloudflare/CAPTCHA gates; if an upstream store blocks or rate-limits requests (`403`/`429`/`503` or challenge HTML), `StoreBlockedException` is thrown cleanly and handled according to the active scrape mode.

## Project Structure
```text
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
    └── BazaarCompareFrame.java
```

## Compile, Test, and Run
```bash
# Compile main sources and tests (strict warnings check)
mkdir -p out
javac -Xlint:all -Werror -d out $(find src/main/java src/test/java -name "*.java")

# Run assertion-based tests
java -ea -cp out com.bazaarcompare.BazaarCompareTest

# Run desktop GUI
java -cp out com.bazaarcompare.Main
# or: ./run.sh

# Run CLI demo (offline snapshot mode)
java -cp out com.bazaarcompare.Main --cli

# Run CLI demo against live store APIs (with snapshot fallback)
java -cp out com.bazaarcompare.Main --cli --live
```
