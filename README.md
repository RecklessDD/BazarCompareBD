# BazaarCompare BD

Local Online Grocery Price & Basket Optimizer — a Java Swing desktop application (zero external JAR dependencies, pure JDK 17+/25) built around OOP principles for CSE 215.

## Features
- **Bangladeshi Platform Scrapers**: Chaldal, Shwapno, Pandamart (foodpanda), Meena Bazar, and Agora with parallel `HttpClient` scraping, anti-bot/Cloudflare detection (`StoreBlockedException`), and instant Demo Snapshot fallback.
- **Messy Data Normalization**: Parses `500 gm`, `1.5 Kg`, `2 x 500 ml`, `1 Ltr`, `1 hali` (4 pcs), `1 dozen` (12 pcs) and currency formats (`৳ 85`, `Tk. 1,250.50`, `BDT 720`, `৳82/-`) into comparable normalized unit prices (`৳/kg`, `৳/L`, `৳/pc`).
- **Strategy-Pattern Basket Optimizer**:
  - `SingleStoreStrategy`: Cheapest single-store checkout respecting stock availability and free-delivery thresholds.
  - `SplitBasketStrategy`: Exact subset optimizer balancing per-item savings against multiple delivery fees.
- **Interactive Desktop UI (`Swing`)**:
  1. Price Search & Unit Normalizer (highlights cheapest unit price)
  2. Basket Optimizer (Single-Store vs. Split-Cart comparison + itemized receipt)
  3. Messy Data & Exception Lab (`UnitParseException`, `OutOfStockException`, `StoreBlockedException`)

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
# Compile main sources and tests
mkdir -p out
javac -d out $(find src/main/java src/test/java -name "*.java")

# Run assertion-based tests
java -ea -cp out com.bazaarcompare.BazaarCompareTest

# Run desktop GUI
java -cp out com.bazaarcompare.Main

# Or run CLI demo
java -cp out com.bazaarcompare.Main --cli
```
