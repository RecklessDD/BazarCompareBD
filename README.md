<div align="center">

# BazaarCompare BD

**Real-time grocery price comparison and smart basket optimization across Bangladesh's top online supermarkets.**

![Java](https://img.shields.io/badge/Java-17%2B-ED8B00?style=flat-square&logo=openjdk&logoColor=white)
![Platform](https://img.shields.io/badge/Platform-Desktop%20%7C%20Android-2D3A4F?style=flat-square)
![UI](https://img.shields.io/badge/UI-Swing%20%2B%20FlatLaf%203.8-047857?style=flat-square)
![Course](https://img.shields.io/badge/Course-CSE%20215L-blue?style=flat-square)

</div>

---

## Why BazaarCompare BD?

Comparing grocery prices in Bangladesh is surprisingly hard. One store sells oil in a **5 L** bottle, another in **1 L**, and eggs come in **single pieces**, **hali (4)**, or **dozen (12)**—plus every store has its own delivery fee and free-delivery threshold.

**BazaarCompare BD** solves this automatically:
1. Queries **5 major Bangladeshi online grocery stores** in parallel.
2. **Normalizes** messy pack sizes (English & Bengali) into fair per-unit prices (`৳/kg`, `৳/L`, `৳/pc`).
3. **Optimizes** your shopping basket by comparing a **Single Store** checkout against a **Cheapest Split** checkout across multiple stores—factoring in stock availability and delivery fee waivers.

---

## Key Features

- **Parallel Live Fetching & Progressive Loading** — Queries all 5 stores concurrently on a bounded thread pool with a per-store `Semaphore` limit (`3`), in-flight request coalescing (`CompletableFuture`), and a 90s LRU cache (`LinkedHashMap`) so fast stores appear immediately without waiting for the slowest site.
- **Smart Unit & Price Normalization** — Converts labels like `500 gm`, `1.5 kg`, `2 x 500 ml`, `60*8g`, `1 hali`, `1 dozen`, `1/2 kg`, tolerance strings (`± 500 gm`), and Bengali units/numerals (`৫০০ গ্রাম`, `২ কেজি`, `১ লিটার`) into comparable base units.
- **Dual Browsing Views** — Switch seamlessly between **Grouped List View** (side-by-side store comparison cards) and **Foodpanda-style Grid View** (horizontal category shelves with square product cards and quick `+` buttons).
- **Basket Optimizer (Strategy Pattern)** — Starts empty and stores items you add with `− / +` quantity steppers. Compares **Cheapest split** (evaluating store subsets against multiple delivery fees) vs. **Single store** checkout.
- **Fast Two-Tier Image Caching** — Caches downsampled product thumbnails in memory (`O(1)` lookup) and on disk (`image_cache/`), with redirect handling, failed-URL cooldowns, and consistent white `#FFFFFF` image backgrounds.
- **Adaptive Light & Pure AMOLED Dark Mode** — Follows system theme automatically on startup with a live toggle, featuring a clean **Light Mode** and a YouTube-style **`#000000` Pure Black Dark Mode**.
- **Search Suggestions** — Shows subtle popular searches when focused & empty, and debounced live autocomplete suggestions as you type.
- **CLI Mode Included** — Run `--cli` for a quick terminal price comparison and basket optimization report.

---

## Supported Stores

| Store | Fetch Method | Delivery Fee | Free Delivery At |
|---|---|---|---|
| **Chaldal** | `POST` JSON API (`catalog.chaldal.com/searchPersonalized`) | ৳49 | ৳1,500 |
| **Shwapno** | `GET` REST API (`shwapno.com/api/search`) | ৳59 | ৳1,200 |
| **Pandamart** | `POST` GraphQL API (`bd.fd-api.com/graphql`) | ৳39 | ৳999 |
| **Meena Bazar** | `POST` REST API (`mbonlineapi.com/api/front/search/product`) | ৳50 | ৳1,500 |
| **Agora** | `GET` HTML Storefront (Base64 query, `agorasuperstores.com/search`) | ৳60 | ৳1,800 |

> **Note:** Public storefront endpoints are queried directly without bypassing anti-bot or CAPTCHA protections. If a store rate-limits or blocks a request (`403`/`429`/`503` or challenge HTML), `StoreBlockedException` isolates it cleanly as `BLOCKED` while the remaining stores continue returning `LIVE` results.

---

## How It Works (Architecture)

```mermaid
flowchart LR
    UI["Desktop UI (Swing + FlatLaf)\n/ Android UI (Material 3)"] --> Engine["ComparisonEngine\n(LRU Cache + Coalescing)"]
    Engine -->|"Parallel + Semaphore(3)"| Scrapers["AbstractGroceryScraper\n(Chaldal · Shwapno · Pandamart\nMeena Bazar · Agora)"]
    Scrapers --> Norm["NormalizedQuantity\n& UnitType"]
    Norm --> Opt["BasketOptimizer\n(SingleStore · SplitBasket)"]
    Opt --> UI
```

### Core Java & OOP Concepts Applied
- **Abstraction & Template Method Pattern** — `GroceryScraper` interface + `AbstractGroceryScraper` superclass share HTTP transport, anti-bot detection, and delivery fee math; each store subclass only overrides URL construction and response parsing.
- **Polymorphism & Strategy Pattern** — `BasketOptimizer` interface implemented by `SingleStoreStrategy` and `SplitBasketStrategy` makes checkout optimization swappable at runtime.
- **Encapsulation & Immutability** — `ProductListing`, `NormalizedQuantity`, `BasketItem`, and `BasketResult` enforce validation in constructors and expose unmodifiable collections.
- **Custom Checked Exceptions** — `UnitParseException`, `StoreBlockedException`, and `OutOfStockException` handle malformed product labels, network/store blocks, and stock shortages gracefully without crashing the app.
- **Concurrency & Data Structures** — `ThreadPoolExecutor`, `CompletableFuture`, `Semaphore`, `ConcurrentHashMap`, LRU `LinkedHashMap`, and `UnitType` enums with `switch` expressions.

---

## Project Structure (Desktop)

```text
BazaarCompare BD/
├── lib/
│   └── flatlaf-3.8.jar
├── run.sh
└── src/
    ├── main/java/com/bazaarcompare/
    │   ├── Main.java                 # GUI & --cli entry point
    │   ├── model/                    # ProductListing, NormalizedQuantity, UnitType, BasketItem, BasketResult
    │   ├── exception/                # StoreBlockedException, UnitParseException, OutOfStockException
    │   ├── scraper/                  # GroceryScraper, AbstractGroceryScraper, LiveHtmlParser & 5 store scrapers
    │   ├── optimizer/                # BasketOptimizer, SingleStoreStrategy, SplitBasketStrategy, OptimizerSupport
    │   ├── service/                  # ComparisonEngine (cache, coalescing, progressive streaming)
    │   └── ui/                       # Theme, UiComponents, ProductGroupingHelper, ProductImageLoader, BazaarCompareFrame
    └── test/java/com/bazaarcompare/
        └── BazaarCompareTest.java    # Assertion-based test suite
```

*(A companion native Android version using the same core backend architecture lives in the sibling `BazaarCompareAndroid` project.)*

---

## Getting Started

### Prerequisites
- **JDK 17+**
- *(Optional)* `python3` + `Pillow` for decoding WebP thumbnails from Shwapno and Meena Bazar on desktop (falls back to a placeholder icon if unavailable).

### Run the Desktop App
```bash
# Quick compile & launch
./run.sh

# Or run in CLI mode
./run.sh --cli
```

### Compile & Run Tests Manually
```bash
mkdir -p out
javac -cp "lib/*" -d out $(find src/main/java src/test/java -name "*.java")
java -ea -cp "lib/*:out" com.bazaarcompare.BazaarCompareTest
```

---

## Author

Developed by **Jotirmoy Das Dhiman** as a Java OOP project for **CSE 215L**.

## Disclaimer

This project is built strictly for educational purposes. Product prices, stock availability, and delivery fees are fetched live from publicly accessible store endpoints and may change at any time. All store names and trademarks belong to their respective owners.
