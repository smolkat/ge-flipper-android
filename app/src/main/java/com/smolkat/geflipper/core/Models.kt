package com.smolkat.geflipper.core

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    AMOLED("AMOLED"),
    LIGHT("Light")
}

enum class AccentPalette(val label: String, val hex: Int, val onAccentHex: Int) {
    GOLD("Gold", 0xFFF59E0B.toInt(), 0xFF0F141C.toInt()),
    EMERALD("Emerald", 0xFF10B981.toInt(), 0xFF052E16.toInt()),
    RUNE("Rune", 0xFF38BDF8.toInt(), 0xFF082F49.toInt()),
    CRIMSON("Crimson", 0xFFF43F5E.toInt(), 0xFFFFFFFF.toInt())
}

enum class ItemCategory(val label: String) {
    ALL("All"),
    FAVORITES("Starred"),
    RUNES("Runes"),
    FOOD("Food"),
    POTIONS("Potions"),
    AMMO("Ammo"),
    HERBS("Herbs"),
    RESOURCES("Resources"),
    GEAR("Gear"),
    CUSTOM("Custom")
}

enum class SortOption(val label: String) {
    SCORE_DESC("Flip Score"),
    PROFIT_DESC("Max Profit (4h)"),
    GP_PER_HR_DESC("Est. GP / Hr"),
    ROI_DESC("Net ROI %"),
    MARGIN_DESC("Margin (GP)"),
    SPEED_ASC("Fastest Flip"),
    VOLUME_DESC("24h Volume"),
    CAPITAL_ASC("Lowest Capital"),
    NAME_ASC("Name (A–Z)")
}

enum class FillEase(val label: String, val rank: Int) {
    VERY_EASY("Very Easy", 0),
    EASY("Easy", 1),
    MODERATE("Moderate", 2),
    SLOW("Slow", 3),
    HARD("Hard", 4),
    VERY_SLOW("Very Slow", 5)
}

enum class SlotStatus(val label: String) {
    BUYING("Buying"),
    SELLING("Selling"),
    READY("Ready")
}

data class PricePoint(
    val timestampSec: Long,
    val avgLow: Long?,
    val avgHigh: Long?,
    val volLow: Long,
    val volHigh: Long
) {
    val midpoint: Double?
        get() = when {
            avgLow != null && avgHigh != null && avgLow > 0L && avgHigh > 0L -> (avgLow + avgHigh) / 2.0
            avgHigh != null && avgHigh > 0L -> avgHigh.toDouble()
            avgLow != null && avgLow > 0L -> avgLow.toDouble()
            else -> null
        }

    val totalVolume: Long get() = (volLow + volHigh).coerceAtLeast(0L)
}

data class ItemHistory(
    val itemId: Int,
    val fetchedAtMillis: Long,
    val hourly: List<PricePoint>,
    val sixHourly: List<PricePoint>
)

enum class MarketRegime(val label: String) {
    RANGE_BOUND("Range-Bound"),
    UPTREND("Uptrend"),
    DOWNTREND("Downtrend"),
    SPIKE_TOP("Spike Top"),
    CRASH_DIP("Crash Dip"),
    VOLATILE("Volatile"),
    NO_HISTORY("24h Only")
}

enum class TradeVerdict(val label: String) {
    STRONG_FLIP("Strong Flip"),
    GOOD_FLIP("Good Flip"),
    CAUTION("Caution"),
    AVOID_SPIKE("Avoid Spike"),
    AVOID_FALLING("Avoid Falling"),
    WAIT_DATA("24h Only")
}

data class TechnicalReport(
    val hasDeepHistory: Boolean,
    val points7d: Int,
    val points30d: Int,
    val points90d: Int,
    val median7d: Double?,
    val median30d: Double?,
    val sma7d: Double?,
    val sma30d: Double?,
    val ema24h: Double?,
    val ema7d: Double?,
    val madZ7d: Double,
    val madZ30d: Double,
    val pctVs7dMedian: Double,
    val pctVs30dMedian: Double,
    val percentile7d: Double?,
    val percentile30d: Double?,
    val rsi14_7d: Double?,
    val rsi14_30d: Double?,
    val bbPercentB: Double?,
    val bbUpper: Double?,
    val bbLower: Double?,
    val slope7dPctPerDay: Double,
    val slope30dPctPerDay: Double,
    val volatility7dPct: Double,
    val volatility30dPct: Double,
    val medianSpread7dPct: Double?,
    val spreadRatioVs7d: Double?,
    val volumeZScore: Double,
    val sellPressureRatio: Double,
    val meanReversionDownProb: Double,
    val riskScore: Int,
    val regime: MarketRegime,
    val verdict: TradeVerdict,
    val safeBuyPrice: Long,
    val safeSellPrice: Long,
    val scorePenalty: Int,
    val reasons: List<String>
)

data class FlipItem(
    val id: Int,
    val name: String,
    val category: ItemCategory,
    val limit: Int,
    val low: Long,
    val high: Long,
    val vol1hLow: Long,
    val vol1hHigh: Long,
    val vol24hLow: Long,
    val vol24hHigh: Long,
    val lowTime: Long? = null,
    val highTime: Long? = null,
    val taxExempt: Boolean = false,
    val isCustom: Boolean = false,
    val avg1hLow: Long = 0L,
    val avg1hHigh: Long = 0L,
    val avg6hLow: Long = 0L,
    val avg6hHigh: Long = 0L,
    val avg24hLow: Long = 0L,
    val avg24hHigh: Long = 0L
)

data class WikiMappingItem(
    val id: Int,
    val name: String,
    val limit: Int,
    val members: Boolean
)

data class FillEstimate(
    val hours: Double,
    val ratePerHour: Double,
    val effectiveRatePerHour: Double,
    val ease: FillEase
)

enum class RiskFlag(val label: String) {
    STALE("Stale"),
    LOW_VOL("Low Vol"),
    WIDE_SPREAD("Wide Spread"),
    TAX_EXEMPT("0% Tax"),
    LIMIT_HIT("Limit Hit"),
    SPIKE_HIGH("Spike Trap"),
    OVERBOUGHT("Overbought"),
    FALLING("Falling"),
    ABNORMAL_SPREAD("Fake Spread"),
    VOLATILE("Volatile"),
    UNVERIFIED("24h Only")
}

data class AnalyzedItem(
    val item: FlipItem,
    val limitReached: Boolean,
    val limitRemainingMs: Long,
    val isFavorite: Boolean,
    val taxPerUnit: Long,
    val netMargin: Long,
    val roiPct: Double,
    val maxProfit: Long,
    val effectiveMaxProfit: Long,
    val capitalRequired: Long,
    val totalVol24h: Long,
    val totalVol1h: Long,
    val buyEst: FillEstimate,
    val sellEst: FillEstimate,
    val roundTripHours: Double,
    val gpPerHour: Double,
    val flipScore: Int,
    val rawFlipScore: Int,
    val riskFlags: List<RiskFlag>,
    val suggestedBuy: Long,
    val suggestedSell: Long,
    val technical: TechnicalReport
)

data class GeSlot(
    val slotId: String,
    val itemId: Int,
    val itemName: String,
    val qty: Int,
    val buyPrice: Long,
    val targetSellPrice: Long,
    val status: SlotStatus,
    val startedAtMillis: Long,
    val taxExempt: Boolean = false
) {
    val invested: Long get() = buyPrice * qty.toLong()
    val expectedTaxPerUnit: Long get() = GeMath.calcGeTax(targetSellPrice, taxExempt)
    val expectedProfit: Long get() = (targetSellPrice - expectedTaxPerUnit - buyPrice) * qty.toLong()
    val breakEvenSell: Long get() = GeMath.calcBreakEvenSell(buyPrice, taxExempt)
    val isBelowBreakEven: Boolean get() = targetSellPrice < breakEvenSell
}

data class SlotMarketDelta(
    val liveLow: Long,
    val liveHigh: Long,
    val buyDeltaFromLive: Long,
    val sellDeltaFromLive: Long
) {
    companion object {
        fun compute(slot: GeSlot, liveItem: FlipItem): SlotMarketDelta {
            return SlotMarketDelta(
                liveLow = liveItem.low,
                liveHigh = liveItem.high,
                buyDeltaFromLive = liveItem.low - slot.buyPrice,
                sellDeltaFromLive = liveItem.high - slot.targetSellPrice
            )
        }
    }
}

data class LimitEntry(
    val itemId: Int,
    val itemName: String,
    val resetAtMillis: Long
)

data class FlipRecord(
    val id: String,
    val itemId: Int,
    val itemName: String,
    val qty: Int,
    val buyPrice: Long,
    val sellPrice: Long,
    val taxPaid: Long,
    val netProfit: Long,
    val completedAtMillis: Long
) {
    val invested: Long get() = buyPrice * qty.toLong()
    val roiPct: Double get() = if (invested > 0L) (netProfit.toDouble() / invested.toDouble()) * 100.0 else 0.0
}

data class FilterState(
    val category: ItemCategory = ItemCategory.ALL,
    val searchQuery: String = "",
    val profitableOnly: Boolean = true,
    val fitsStackOnly: Boolean = false,
    val fitsSlotOnly: Boolean = false,
    val fastOnly: Boolean = false,
    val hideLimitHit: Boolean = false,
    val safeTaOnly: Boolean = false,
    val sortBy: SortOption = SortOption.SCORE_DESC
)

data class AppSettings(
    val capitalGp: Long = 11_000_000L,
    val reserveGp: Long = 2_000_000L,
    val maxSlots: Int = 8,
    val autoSyncMinutes: Int = 5,
    val limitNotifications: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accent: AccentPalette = AccentPalette.GOLD
) {
    val deployableGp: Long get() = (capitalGp - reserveGp).coerceAtLeast(0L)
    val slotBudgetGp: Long get() = if (maxSlots > 0) deployableGp / maxSlots.toLong() else deployableGp
}

data class CalcScenario(
    val label: String,
    val buyPrice: Long,
    val sellPrice: Long,
    val netProfit: Long,
    val roiPct: Double,
    val buyEst: FillEstimate,
    val sellEst: FillEstimate
)
