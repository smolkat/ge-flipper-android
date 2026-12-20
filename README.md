# GEFlipper (Android)

An ultra-lightweight, pure-Kotlin native Android app for Old School RuneScape (OSRS) Grand Exchange flipping.

Zero runtime third-party dependencies (`android.useAndroidX=false`), pure Android SDK views + custom `Canvas` charts + monochrome vector drawables, shrunk via R8 for a tiny APK footprint.

## Features

- **Live Wiki API Sync (`prices.runescape.wiki`)** — fetches `/latest`, `/1h`, and `/24h` price/volume flows with offline caching and built-in **500-item** curated snapshot fallback across Runes, Food, Potions, Ammo, Herbs, Resources, and Gear. Includes configurable auto-sync (Manual / 1m / 5m / 15m).
- **Add Any OSRS Item** — searches the full Wiki `/mapping` catalog (2,000+ tradeable items cached locally) and adds custom items straight to your watchlist.
- **Multi-Timeframe Technical Analysis & Anomaly Detection (`7D / 30D / 90D`)** — pure-Kotlin statistical & logistic multi-factor risk engine combining MAD Modified Z-Score spike detection, Wilder RSI-14, Bollinger Bands (`%B`), Donchian percentile rank, OLS trend slope, realized volatility, spread sustainability, and dump-volume pressure. Includes bulk `/1h` + `/6h` + `/24h` intraday checks across all 500 items, polite background Top-30 enrichment, a custom `Canvas` price chart with red anomaly spike dots, `Safe TA` filter, plain-English verdict reasons, and one-tap Safe Entry prices so temporary pump-and-dump spikes are penalized and avoided automatically.
- **Exact OSRS 2% GE Tax Math** — floored 2% seller tax, exempt under 50 GP & bonds, 5M GP cap (250M+ sell), and exact break-even sell calculation.
- **Interactive Flip Simulator** — supports OSRS GP shorthand (`11m`, `2.5m`, `500k`), `+1/-1 GP` & `Break-Even` presets, custom `Canvas` cost/tax/profit breakdown bar, 24h directional volume flow bar, and 3 aggression scenarios (*Fast*, *Your Offer*, *Patient*).
- **8-Slot GE Tracker & Locked Trade Prices** — locks your buy price, target sell price, and quantity until the trade completes so live Wiki syncs never overwrite what you bought at or plan to sell for. Shows a `LOCKED` strip on Market cards, locks Simulator inputs with live market delta comparison, provides explicit **Edit Lock**, break-even warnings, live post-tax **Log Profit** preview, Locked / Deployable / Reserve GP bar, win rate, and a profit bar chart.
- **Real 4-Hour Buy Limit Timers** — replaces static checkboxes with live wall-clock countdown timers that auto-expire and optionally fire notifications when limits reset.
- **Dynamic Runtime Themes** — System / Dark / AMOLED / Light + 4 accent palettes (Gold, Emerald, Rune, Crimson) with tabular numerals (`tnum`).

## Architecture

```text
app/src/main/java/com/smolkat/geflipper/
├── core/        # Pure Kotlin math, models, default 500-item snapshot (JVM-tested)
├── data/        # SharedPreferences + org.json store, WikiApiClient, FlipController
├── receiver/    # LimitResetReceiver (4h GE buy limit reset notifications)
└── ui/          # UiTheme, custom Canvas charts, Market / Simulator / Slots / Settings
```

## Build & Download APKs (GitHub Actions)

Every push runs JVM unit tests and builds Debug & Release APKs in `.github/workflows/build.yml`.

```bash
gh run download <RUN_ID> -R smolkat/ge-flipper-android -n GEFlipper-release-apk
```

To publish a tagged release:

```bash
git tag v1.0.0 && git push --tags
```

### Optional Release Signing Secrets

By default, CI signs the release APK with the debug keystore so it is immediately installable. To sign with your own keystore, add these repository secrets:

- `RELEASE_KEYSTORE_BASE64`
- `RELEASE_KEYSTORE_PASSWORD`
- `RELEASE_KEY_ALIAS`
- `RELEASE_KEY_PASSWORD`

## Verification

Unit tests cover OSRS tax/cap/exempt math, exact break-even prices, GP shorthand parsing, fill-time aggression ordering, Flip Score, limit-hit exclusion, slot budgets, and scenario generation.
