package com.smolkat.geflipper.core

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object GeMath {
    const val GE_TAX_CAP: Long = 5_000_000L
    const val GE_TAX_MIN_PRICE: Long = 50L
    const val FOUR_HOURS_MS: Long = 4L * 60L * 60L * 1000L

    /**
     * Exact OSRS 2% Grand Exchange tax per item:
     * - 0 GP for tax-exempt items or sell prices < 50 GP
     * - floor(sellPrice * 0.02) = (sellPrice - sellPrice % 50) / 50
     * - capped at 5,000,000 GP (sellPrice >= 250,000,000 GP)
     */
    fun calcGeTax(sellPrice: Long, taxExempt: Boolean = false): Long {
        if (taxExempt || sellPrice < GE_TAX_MIN_PRICE) return 0L
        val floored = (sellPrice - (sellPrice % 50L)) / 50L
        return min(GE_TAX_CAP, floored)
    }

    /**
     * Exact minimum sell price S such that (S - calcGeTax(S)) >= buyPrice.
     */
    fun calcBreakEvenSell(buyPrice: Long, taxExempt: Boolean = false): Long {
        val buy = max(0L, buyPrice)
        if (taxExempt || buy < GE_TAX_MIN_PRICE) return buy
        if (buy > 245_000_000L) return buy + GE_TAX_CAP
        val remainder = buy % 49L
        val quotient = (buy - remainder) / 49L
        return if (remainder == 0L) {
            50L * quotient - 1L
        } else {
            50L * quotient + remainder
        }
    }

    /**
     * Parses user-entered GP strings with OSRS shorthands:
     * e.g., "11m" -> 11_000_000, "2.5m" -> 2_500_000, "500k" -> 500_000,
     * "1,250,000" -> 1_250_000, "1.2b" -> 1_200_000_000.
     */
    fun parseGpInput(raw: String): Long? {
        val cleaned = raw.trim().lowercase(Locale.US)
            .replace(",", "")
            .replace("_", "")
            .replace("gp", "")
            .replace(" ", "")
        if (cleaned.isEmpty()) return null

        val multiplier: Double
        val numericPart: String
        when {
            cleaned.endsWith("b") -> {
                multiplier = 1_000_000_000.0
                numericPart = cleaned.dropLast(1)
            }
            cleaned.endsWith("m") -> {
                multiplier = 1_000_000.0
                numericPart = cleaned.dropLast(1)
            }
            cleaned.endsWith("k") -> {
                multiplier = 1_000.0
                numericPart = cleaned.dropLast(1)
            }
            else -> {
                multiplier = 1.0
                numericPart = cleaned
            }
        }
        val value = numericPart.toDoubleOrNull() ?: return null
        if (!value.isFinite() || value < 0.0) return null
        val result = (value * multiplier).roundToLong()
        return result.coerceAtLeast(0L)
    }

    fun formatGp(amount: Long): String {
        return NumberFormat.getIntegerInstance(Locale.US).format(amount)
    }

    fun formatSignedGp(amount: Long): String {
        val prefix = if (amount > 0L) "+" else ""
        return prefix + formatGp(amount)
    }

    fun formatCompact(amount: Long): String {
        val absVal = if (amount < 0L) -amount else amount
        val sign = if (amount < 0L) "-" else ""
        return when {
            absVal >= 1_000_000_000L -> {
                val v = absVal / 1_000_000_000.0
                sign + String.format(Locale.US, if (v >= 10.0) "%.1fB" else "%.2fB", v)
            }
            absVal >= 1_000_000L -> {
                val v = absVal / 1_000_000.0
                sign + String.format(Locale.US, if (v >= 10.0) "%.1fM" else "%.2fM", v)
            }
            absVal >= 1_000L -> {
                val v = absVal / 1_000.0
                sign + String.format(Locale.US, if (v >= 100.0) "%.0fK" else "%.1fK", v)
            }
            else -> sign + absVal.toString()
        }
    }

    fun formatDurationHours(hours: Double): String {
        if (!hours.isFinite() || hours > 168.0) return "7d+"
        val mins = hours * 60.0
        return when {
            mins < 1.0 -> "<1m"
            mins < 60.0 -> "${mins.roundToInt()}m"
            hours < 24.0 -> String.format(Locale.US, "%.1fh", hours)
            else -> String.format(Locale.US, "%.1fd", hours / 24.0)
        }
    }

    fun formatCountdownMs(remainingMs: Long): String {
        if (remainingMs <= 0L) return "Ready"
        val totalSec = remainingMs / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return when {
            h > 0L -> String.format(Locale.US, "%dh %02dm", h, m)
            m > 0L -> String.format(Locale.US, "%dm %02ds", m, s)
            else -> "${s}s"
        }
    }

    fun formatAgeSeconds(ageSeconds: Long): String {
        if (ageSeconds < 0L) return "now"
        return when {
            ageSeconds < 60L -> "${ageSeconds}s ago"
            ageSeconds < 3600L -> "${ageSeconds / 60L}m ago"
            ageSeconds < 86400L -> "${ageSeconds / 3600L}h ago"
            else -> "${ageSeconds / 86400L}d ago"
        }
    }

    /**
     * Empirical Bayes directional fill-time estimator ported and hardened from the original tool.
     */
    fun estimateOrderFill(
        item: FlipItem,
        qty: Int,
        isBuy: Boolean,
        customPrice: Long? = null,
        latestRefTimeSec: Long? = null
    ): FillEstimate {
        val v1hSelf = (if (isBuy) item.vol1hLow else item.vol1hHigh).coerceAtLeast(0L).toDouble()
        val v24hSelf = (if (isBuy) item.vol24hLow else item.vol24hHigh).coerceAtLeast(0L).toDouble()
        val v1hOther = (if (isBuy) item.vol1hHigh else item.vol1hLow).coerceAtLeast(0L).toDouble()
        val v24hOther = (if (isBuy) item.vol24hHigh else item.vol24hLow).coerceAtLeast(0L).toDouble()

        val rateSelf = (v1hSelf + (v24hSelf / 24.0)) / 2.0
        val rateOther = (v1hOther + (v24hOther / 24.0)) / 2.0
        val totalRate = rateSelf + rateOther

        if (rateSelf <= 0.0 || qty <= 0) {
            return FillEstimate(
                hours = if (qty <= 0) 0.0 else Double.POSITIVE_INFINITY,
                ratePerHour = rateSelf,
                effectiveRatePerHour = 0.0,
                ease = FillEase.VERY_SLOW
            )
        }

        val shareRatio = if (totalRate > 0.0) rateSelf / totalRate else 0.5
        val pressureFactor = (0.5 + shareRatio).coerceIn(0.55, 1.35)
        val spreadPct = if (item.low > 0L) max(0.0, ((item.high - item.low).toDouble() / item.low.toDouble()) * 100.0) else 0.0
        val spreadFactor = 1.0 / (1.0 + spreadPct / 4.0)

        var recencyFactor = 1.0
        val tradeTime = if (isBuy) item.lowTime else item.highTime
        if (latestRefTimeSec != null && tradeTime != null && tradeTime > 0L) {
            val ageMinutes = max(0.0, (latestRefTimeSec - tradeTime).toDouble() / 60.0)
            if (ageMinutes > 10.0) {
                recencyFactor = max(0.4, 1.0 / (1.0 + (ageMinutes - 10.0) / 60.0))
            }
        }

        var aggressionFactor = 1.0
        if (customPrice != null && customPrice > 0L && item.low > 0L && item.high > 0L) {
            val span = max(1.0, (item.high - item.low).toDouble())
            if (isBuy) {
                aggressionFactor = when {
                    customPrice >= item.high -> 12.0
                    customPrice > item.low -> 1.0 + 5.0 * ((customPrice - item.low).toDouble() / span)
                    customPrice < item.low -> {
                        val distPct = ((item.low - customPrice).toDouble() / item.low.toDouble()) * 100.0
                        max(0.05, exp(-distPct * 0.45))
                    }
                    else -> 1.0
                }
            } else {
                aggressionFactor = when {
                    customPrice <= item.low -> 12.0
                    customPrice < item.high -> 1.0 + 5.0 * ((item.high - customPrice).toDouble() / span)
                    customPrice > item.high -> {
                        val distPct = ((customPrice - item.high).toDouble() / item.high.toDouble()) * 100.0
                        max(0.05, exp(-distPct * 0.45))
                    }
                    else -> 1.0
                }
            }
        }

        val effRate = rateSelf * 0.30 * pressureFactor * spreadFactor * recencyFactor * aggressionFactor
        val hours = qty.toDouble() / effRate
        val mins = hours * 60.0

        val ease = when {
            mins <= 15.0 -> FillEase.VERY_EASY
            mins <= 60.0 -> FillEase.EASY
            hours <= 4.0 -> FillEase.MODERATE
            hours <= 12.0 -> FillEase.SLOW
            else -> FillEase.HARD
        }

        return FillEstimate(
            hours = hours,
            ratePerHour = rateSelf,
            effectiveRatePerHour = effRate,
            ease = ease
        )
    }

    /**
     * Suggests a realistic +1 / -1 GP undercut/overcut price inside the spread when room permits.
     */
    fun suggestBuyPrice(item: FlipItem): Long {
        val spread = item.high - item.low
        return when {
            spread >= 100_000L -> item.low + max(1L, spread / 20L)
            spread >= 10_000L -> item.low + max(1L, spread / 25L)
            spread >= 4L -> item.low + 1L
            else -> item.low
        }
    }

    fun suggestSellPrice(item: FlipItem): Long {
        val spread = item.high - item.low
        return when {
            spread >= 100_000L -> item.high - max(1L, spread / 20L)
            spread >= 10_000L -> item.high - max(1L, spread / 25L)
            spread >= 4L -> item.high - 1L
            else -> item.high
        }
    }

    /**
     * Composite 0–100 Flip Score blending profit magnitude, ROI, fill speed, liquidity, and freshness.
     */
    fun computeFlipScore(
        netMargin: Long,
        roiPct: Double,
        maxProfit: Long,
        roundTripHours: Double,
        totalVol24h: Long,
        isStale: Boolean,
        spreadPct: Double
    ): Int {
        if (netMargin <= 0L || maxProfit <= 0L) return 0

        // Profit score (0-35): log scale peaking around 1M+ per 4h
        val profitScore = ((ln(maxProfit.toDouble() + 1.0) / ln(1_000_000.0)) * 35.0).coerceIn(0.0, 35.0)
        // ROI score (0-25): peaks around 4%+ post-tax ROI
        val roiScore = (roiPct / 4.0 * 25.0).coerceIn(0.0, 25.0)
        // Speed score (0-25): <=0.5h gets full 25, >=8h gets low score
        val speedScore = when {
            !roundTripHours.isFinite() -> 0.0
            roundTripHours <= 0.5 -> 25.0
            roundTripHours <= 1.5 -> 21.0
            roundTripHours <= 4.0 -> 15.0 + (4.0 - roundTripHours) / 2.5 * 6.0
            roundTripHours <= 12.0 -> 5.0 + (12.0 - roundTripHours) / 8.0 * 10.0
            else -> 2.0
        }
        // Liquidity score (0-15)
        val volScore = ((ln(totalVol24h.toDouble() + 1.0) / ln(5_000_000.0)) * 15.0).coerceIn(0.0, 15.0)

        var total = profitScore + roiScore + speedScore + volScore
        if (isStale) total -= 12.0
        if (spreadPct > 8.0) total -= 8.0

        return total.roundToInt().coerceIn(1, 100)
    }

    fun analyzeItem(
        item: FlipItem,
        limitResetAtMillis: Long?,
        nowMillis: Long,
        isFavorite: Boolean,
        latestRefTimeSec: Long?,
        history: ItemHistory? = null
    ): AnalyzedItem {
        val remainingMs = if (limitResetAtMillis != null && limitResetAtMillis > nowMillis) {
            limitResetAtMillis - nowMillis
        } else {
            0L
        }
        val limitReached = remainingMs > 0L

        val tax = calcGeTax(item.high, item.taxExempt)
        val netMargin = (item.high - tax) - item.low
        val roiPct = if (item.low > 0L) (netMargin.toDouble() / item.low.toDouble()) * 100.0 else 0.0
        val effectiveLimit = item.limit.coerceAtLeast(1)
        val maxProfit = netMargin * effectiveLimit.toLong()
        val effectiveMaxProfit = if (limitReached) 0L else maxProfit
        val capitalReq = item.low * effectiveLimit.toLong()
        val totalVol24h = (item.vol24hLow + item.vol24hHigh).coerceAtLeast(0L)
        val totalVol1h = (item.vol1hLow + item.vol1hHigh).coerceAtLeast(0L)

        val buyEst = estimateOrderFill(item, effectiveLimit, isBuy = true, latestRefTimeSec = latestRefTimeSec)
        val sellEst = estimateOrderFill(item, effectiveLimit, isBuy = false, latestRefTimeSec = latestRefTimeSec)
        val roundTripHours = buyEst.hours + sellEst.hours

        // GP/hr uses at least 0.25h floor so ultra-fast flips don't display absurd 999M/hr
        val gpPerHour = if (maxProfit > 0L && roundTripHours.isFinite()) {
            maxProfit.toDouble() / max(0.25, roundTripHours)
        } else {
            0.0
        }

        val spreadPct = if (item.low > 0L) ((item.high - item.low).toDouble() / item.low.toDouble()) * 100.0 else 0.0
        val oldestTradeSec = listOfNotNull(item.lowTime, item.highTime).minOrNull()
        val isStale = latestRefTimeSec != null && oldestTradeSec != null && (latestRefTimeSec - oldestTradeSec) > 600L

        val technical = TechnicalAnalysis.analyze(item, history)

        val flags = ArrayList<RiskFlag>(6)
        if (limitReached) flags.add(RiskFlag.LIMIT_HIT)
        if (technical.verdict == TradeVerdict.AVOID_SPIKE || technical.regime == MarketRegime.SPIKE_TOP) {
            flags.add(RiskFlag.SPIKE_HIGH)
        }
        if ((technical.rsi14_7d ?: 50.0) >= 70.0) flags.add(RiskFlag.OVERBOUGHT)
        if (technical.verdict == TradeVerdict.AVOID_FALLING || technical.regime == MarketRegime.DOWNTREND) {
            flags.add(RiskFlag.FALLING)
        }
        if (technical.spreadRatioVs7d != null && technical.spreadRatioVs7d >= 2.4 && spreadPct >= 2.5) {
            flags.add(RiskFlag.ABNORMAL_SPREAD)
        }
        if (technical.regime == MarketRegime.VOLATILE) flags.add(RiskFlag.VOLATILE)
        if (!technical.hasDeepHistory) flags.add(RiskFlag.UNVERIFIED)
        if (item.taxExempt || item.high < GE_TAX_MIN_PRICE) flags.add(RiskFlag.TAX_EXEMPT)
        if (isStale) flags.add(RiskFlag.STALE)
        if (totalVol24h < 500L) flags.add(RiskFlag.LOW_VOL)
        if (spreadPct > 8.0) flags.add(RiskFlag.WIDE_SPREAD)

        val rawScore = computeFlipScore(
            netMargin = netMargin,
            roiPct = roiPct,
            maxProfit = maxProfit,
            roundTripHours = roundTripHours,
            totalVol24h = totalVol24h,
            isStale = isStale,
            spreadPct = spreadPct
        )
        // Apply multi-timeframe TA / anomaly / ML risk penalty (and small bonus for verified safe range-bound flips)
        val verifiedBonus = if (technical.hasDeepHistory && technical.verdict == TradeVerdict.STRONG_FLIP && rawScore > 0) 6 else 0
        val adjustedScore = if (rawScore <= 0) 0 else (rawScore - technical.scorePenalty + verifiedBonus).coerceIn(1, 100)

        return AnalyzedItem(
            item = item,
            limitReached = limitReached,
            limitRemainingMs = remainingMs,
            isFavorite = isFavorite,
            taxPerUnit = tax,
            netMargin = netMargin,
            roiPct = roiPct,
            maxProfit = maxProfit,
            effectiveMaxProfit = effectiveMaxProfit,
            capitalRequired = capitalReq,
            totalVol24h = totalVol24h,
            totalVol1h = totalVol1h,
            buyEst = buyEst,
            sellEst = sellEst,
            roundTripHours = roundTripHours,
            gpPerHour = gpPerHour,
            flipScore = adjustedScore,
            rawFlipScore = rawScore,
            riskFlags = flags,
            suggestedBuy = technical.safeBuyPrice,
            suggestedSell = technical.safeSellPrice,
            technical = technical
        )
    }

    fun filterAndSort(
        items: List<AnalyzedItem>,
        filter: FilterState,
        settings: AppSettings
    ): List<AnalyzedItem> {
        val query = filter.searchQuery.trim().lowercase(Locale.US)
        val filtered = items.filter { a ->
            when (filter.category) {
                ItemCategory.ALL -> true
                ItemCategory.FAVORITES -> a.isFavorite
                else -> a.item.category == filter.category
            } &&
                (query.isEmpty() || a.item.name.lowercase(Locale.US).contains(query)) &&
                (!filter.profitableOnly || a.netMargin > 0L) &&
                (!filter.fitsStackOnly || a.capitalRequired <= settings.capitalGp) &&
                (!filter.fitsSlotOnly || a.capitalRequired <= settings.slotBudgetGp) &&
                (!filter.fastOnly || a.roundTripHours <= 4.0) &&
                (!filter.hideLimitHit || !a.limitReached) &&
                (!filter.safeTaOnly || a.technical.verdict !in setOf(TradeVerdict.AVOID_SPIKE, TradeVerdict.AVOID_FALLING))
        }

        val opportunitySort = filter.sortBy in setOf(
            SortOption.SCORE_DESC,
            SortOption.PROFIT_DESC,
            SortOption.GP_PER_HR_DESC,
            SortOption.ROI_DESC,
            SortOption.MARGIN_DESC,
            SortOption.SPEED_ASC
        )

        return filtered.sortedWith { a, b ->
            if (opportunitySort && a.limitReached != b.limitReached) {
                return@sortedWith if (a.limitReached) 1 else -1
            }
            when (filter.sortBy) {
                SortOption.SCORE_DESC -> b.flipScore.compareTo(a.flipScore)
                    .takeIf { it != 0 } ?: b.effectiveMaxProfit.compareTo(a.effectiveMaxProfit)
                SortOption.PROFIT_DESC -> b.effectiveMaxProfit.compareTo(a.effectiveMaxProfit)
                SortOption.GP_PER_HR_DESC -> b.gpPerHour.compareTo(a.gpPerHour)
                SortOption.ROI_DESC -> b.roiPct.compareTo(a.roiPct)
                SortOption.MARGIN_DESC -> b.netMargin.compareTo(a.netMargin)
                SortOption.SPEED_ASC -> a.roundTripHours.compareTo(b.roundTripHours)
                SortOption.VOLUME_DESC -> b.totalVol24h.compareTo(a.totalVol24h)
                SortOption.CAPITAL_ASC -> a.capitalRequired.compareTo(b.capitalRequired)
                SortOption.NAME_ASC -> a.item.name.compareTo(b.item.name, ignoreCase = true)
            }
        }
    }

    /**
     * Generates 3 comparison scenarios for the simulator: Aggressive (fast), Current, and Patient (high margin).
     */
    fun buildScenarios(
        item: FlipItem,
        buyPrice: Long,
        sellPrice: Long,
        qty: Int,
        latestRefTimeSec: Long?
    ): List<CalcScenario> {
        val safeQty = qty.coerceAtLeast(1)
        val spread = (sellPrice - buyPrice).coerceAtLeast(0L)
        val step = when {
            spread >= 10_000L -> max(1L, spread / 10L)
            spread >= 1_000L -> max(1L, spread / 8L)
            spread >= 6L -> 1L
            else -> 0L
        }

        val configs = listOf(
            Triple("Fast (+1/-1)", buyPrice + step, (sellPrice - step).coerceAtLeast(buyPrice + step)),
            Triple("Your Offer", buyPrice, sellPrice),
            Triple("Patient (-1/+1)", (buyPrice - step).coerceAtLeast(1L), sellPrice + step)
        )

        return configs.map { (label, b, s) ->
            val tax = calcGeTax(s, item.taxExempt)
            val netUnit = (s - tax) - b
            val totalProfit = netUnit * safeQty.toLong()
            val roi = if (b > 0L) (netUnit.toDouble() / b.toDouble()) * 100.0 else 0.0
            CalcScenario(
                label = label,
                buyPrice = b,
                sellPrice = s,
                netProfit = totalProfit,
                roiPct = roi,
                buyEst = estimateOrderFill(item, safeQty, isBuy = true, customPrice = b, latestRefTimeSec = latestRefTimeSec),
                sellEst = estimateOrderFill(item, safeQty, isBuy = false, customPrice = s, latestRefTimeSec = latestRefTimeSec)
            )
        }
    }

    fun pickTopOpportunity(analyzed: List<AnalyzedItem>): AnalyzedItem? {
        val safe = analyzed.filter {
            !it.limitReached &&
                it.netMargin > 0L &&
                it.technical.verdict !in setOf(TradeVerdict.AVOID_SPIKE, TradeVerdict.AVOID_FALLING)
        }
        val pool = if (safe.isNotEmpty()) safe else analyzed.filter { !it.limitReached && it.netMargin > 0L }
        return pool.maxWithOrNull(compareBy<AnalyzedItem> { it.flipScore }.thenBy { it.maxProfit })
    }
}
