package com.smolkat.geflipper.core

import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Pure-Kotlin multi-timeframe Technical Analysis, robust MAD anomaly/spike detection,
 * and on-device logistic multi-factor risk classifier.
 *
 * Designed specifically to catch temporary spikes / pump-and-dumps (like Rune dart spiking
 * above its 7d/30d baseline) before recommending a flip, while favoring stable range-bound
 * or gently uptrending items.
 */
object TechnicalAnalysis {

    fun analyze(item: FlipItem, history: ItemHistory?): TechnicalReport {
        val currentMid = when {
            item.low > 0L && item.high > 0L -> (item.low + item.high) / 2.0
            item.high > 0L -> item.high.toDouble()
            item.low > 0L -> item.low.toDouble()
            else -> 0.0
        }
        val currentSpreadPct = if (item.low > 0L && item.high >= item.low) {
            ((item.high - item.low).toDouble() / item.low.toDouble()) * 100.0
        } else {
            0.0
        }

        val sellPressure = run {
            val v1 = (item.vol1hLow + item.vol1hHigh).coerceAtLeast(0L)
            val v24 = (item.vol24hLow + item.vol24hHigh).coerceAtLeast(0L)
            val p1 = if (v1 > 0L) item.vol1hLow.toDouble() / v1.toDouble() else 0.5
            val p24 = if (v24 > 0L) item.vol24hLow.toDouble() / v24.toDouble() else 0.5
            (p1 * 0.6 + p24 * 0.4).coerceIn(0.0, 1.0)
        }

        // If we don't yet have 7d/30d timeseries history, run bulk intraday (1h/6h/24h) anomaly detector
        val hourly = history?.hourly?.filter { it.midpoint != null }.orEmpty()
        val sixHourly = history?.sixHourly?.filter { it.midpoint != null }.orEmpty()
        val hasDeep = hourly.size >= 24 || sixHourly.size >= 16

        if (!hasDeep || currentMid <= 0.0) {
            return analyzeIntradayOnly(item, currentMid, sellPressure)
        }

        // Build 7d window (prefer 1h candles: last 168 pts = 7d; fallback to 6h: last 28 pts)
        val pts7d = if (hourly.size >= 24) hourly.takeLast(168) else sixHourly.takeLast(28)
        val periodsPerDay7d = if (hourly.size >= 24) 24.0 else 4.0
        // Build 30d window (6h candles: last 120 pts = 30d)
        val pts30d = if (sixHourly.size >= 16) sixHourly.takeLast(120) else hourly
        val periodsPerDay30d = if (sixHourly.size >= 16) 4.0 else 24.0
        val pts90d = sixHourly.takeLast(360)

        val closes7d = pts7d.mapNotNull { it.midpoint }
        val closes30d = pts30d.mapNotNull { it.midpoint }

        val med7 = median(closes7d)
        val med30 = median(closes30d)
        val sma7 = mean(closes7d)
        val sma30 = mean(closes30d)
        val ema24h = ema(closes7d.takeLast(24.coerceAtLeast(1)), period = min(12, closes7d.size.coerceAtLeast(1)))
        val ema7 = ema(closes30d, period = min(28, closes30d.size.coerceAtLeast(1)))

        val mad7 = mad(closes7d, med7)
        val mad30 = mad(closes30d, med30)
        // Use a small floor (0.5% of median) so ultra-tight flat items don't blow up Z-scores on a 1 GP tick
        val z7 = modifiedZScore(currentMid, med7, max(mad7, med7 * 0.005))
        val z30 = modifiedZScore(currentMid, med30, max(mad30, med30 * 0.007))

        val pct7 = if (med7 > 0.0) ((currentMid - med7) / med7) * 100.0 else 0.0
        val pct30 = if (med30 > 0.0) ((currentMid - med30) / med30) * 100.0 else 0.0

        val pctile7 = percentileRank(closes7d, currentMid)
        val pctile30 = percentileRank(closes30d, currentMid)

        val rsi7 = rsi14(closes7d)
        val rsi30 = rsi14(closes30d)

        // Bollinger Bands (20-period, 2σ) on 7d series
        val bbWindow = closes7d.takeLast(20)
        val bbMean = mean(bbWindow)
        val bbStd = stdDev(bbWindow, bbMean)
        val bbUpper = bbMean + 2.0 * bbStd
        val bbLower = (bbMean - 2.0 * bbStd).coerceAtLeast(0.0)
        val bbPercentB = if (bbUpper > bbLower) ((currentMid - bbLower) / (bbUpper - bbLower)) else 0.5

        val slope7 = linearSlopePctPerDay(closes7d, periodsPerDay7d)
        val slope30 = linearSlopePctPerDay(closes30d, periodsPerDay30d)

        val vol7 = realizedVolPctPerDay(closes7d, periodsPerDay7d)
        val vol30 = realizedVolPctPerDay(closes30d, periodsPerDay30d)

        // Spread anomaly: compare current live spread % against 7d median candle spread %
        val historicalSpreads = pts7d.mapNotNull { pt ->
            val lo = pt.avgLow ?: return@mapNotNull null
            val hi = pt.avgHigh ?: return@mapNotNull null
            if (lo > 0L && hi >= lo) ((hi - lo).toDouble() / lo.toDouble()) * 100.0 else null
        }
        val medSpread7 = if (historicalSpreads.size >= 8) median(historicalSpreads) else null
        val spreadRatio = if (medSpread7 != null && medSpread7 > 0.15) {
            currentSpreadPct / medSpread7
        } else null

        // Volume anomaly: compare recent 1h/6h average volume against 7d median
        val histVols = pts7d.map { it.totalVolume.toDouble() }
        val medVol = median(histVols)
        val madVol = mad(histVols, medVol)
        val recentVol = pts7d.lastOrNull()?.totalVolume?.toDouble() ?: medVol
        val volZ = if (medVol > 0.0) modifiedZScore(recentVol, medVol, max(madVol, medVol * 0.15)) else 0.0

        // === On-Device Logistic Multi-Factor Downside/Reversion Risk Model ===
        // Calibrated weights emphasizing spike height (MAD Z), overbought RSI, upper BB breakout,
        // upper percentile crowding, abnormal spread, falling slope, and dump volume pressure.
        var logit = -1.65 // base downside risk prior (~16% in clean range-bound market)
        logit += 0.52 * max(0.0, z7 - 0.6).coerceAtMost(5.0)
        logit += 0.45 * max(0.0, z30 - 0.8).coerceAtMost(5.0)
        logit += 0.032 * max(0.0, (rsi7 ?: 50.0) - 58.0)
        logit += 0.018 * max(0.0, (rsi30 ?: 50.0) - 62.0)
        logit += 1.15 * max(0.0, bbPercentB - 0.78).coerceAtMost(1.2)
        logit += 0.90 * max(0.0, (pctile30 - 0.78)).coerceAtMost(0.25) * 4.0
        if (spreadRatio != null && spreadRatio > 1.8) {
            logit += 0.32 * (spreadRatio - 1.8).coerceAtMost(4.0)
        }
        if (slope7 < -0.7) {
            logit += 0.72 * abs(slope7 + 0.7).coerceAtMost(4.0)
        }
        if (slope30 < -0.3) {
            logit += 0.48 * abs(slope30 + 0.3).coerceAtMost(3.5)
        }
        if (sellPressure > 0.62) {
            logit += 1.6 * (sellPressure - 0.62)
        }
        if (vol7 > 3.5) {
            logit += 0.16 * (vol7 - 3.5).coerceAtMost(5.0)
        }
        // Favor stable range-bound items (healthy flips)
        if (abs(z7) < 1.0 && abs(z30) < 1.1 && abs(slope7) < 1.0 && (rsi7 ?: 50.0) in 38.0..62.0) {
            logit -= 0.75
        }
        // Detect sharp upward spike paired with weak/normal volume (classic pump-and-dump)
        val thinPump = pct7 > 5.0 && volZ < 0.8
        if (thinPump) logit += 0.75

        val pDown = sigmoid(logit)
        val riskScore = (pDown * 100.0).roundToInt().coerceIn(2, 99)

        // Classify market regime
        val isSpikeTop = (z7 >= 2.2 && pct7 >= 3.5) ||
            (z30 >= 2.5 && pct30 >= 5.0) ||
            (pct7 >= 7.0 && (rsi7 ?: 50.0) >= 68.0) ||
            (bbPercentB >= 1.05 && pctile7 >= 0.90 && pct7 >= 3.0)
        val isCrashDip = (z7 <= -2.3 && pct7 <= -4.5) || (z30 <= -2.6 && pct30 <= -6.0)
        val isFalling = slope7 <= -1.2 && (pct7 < -1.5 || slope30 <= -0.6)
        val isVolatile = vol7 >= 4.5 || vol30 >= 5.5
        val isUptrend = slope7 >= 0.6 && slope30 >= 0.25 && !isSpikeTop

        val regime = when {
            isSpikeTop -> MarketRegime.SPIKE_TOP
            isCrashDip -> MarketRegime.CRASH_DIP
            isFalling -> MarketRegime.DOWNTREND
            isVolatile -> MarketRegime.VOLATILE
            isUptrend -> MarketRegime.UPTREND
            else -> MarketRegime.RANGE_BOUND
        }

        // Build plain-English reasons & penalty for flipScore
        val reasons = ArrayList<String>(6)
        var penalty = 0

        if (isSpikeTop) {
            penalty += 52
            reasons.add(
                String.format(
                    Locale.US,
                    "Spike trap: +%.1f%% above 7d median (Z=%.1f, 30d %dth %%ile)",
                    pct7, z7, (pctile30 * 100.0).roundToInt()
                )
            )
        } else if (pct7 >= 3.0 || z7 >= 1.5) {
            penalty += 18
            reasons.add(String.format(Locale.US, "Elevated: +%.1f%% vs 7d median (Z=%.1f)", pct7, z7))
        }

        if (pct30 >= 8.0 && z30 >= 2.0) {
            penalty += 22
            reasons.add(String.format(Locale.US, "Stretched vs 30d baseline: +%.1f%% (Z=%.1f)", pct30, z30))
        }

        if ((rsi7 ?: 50.0) >= 70.0) {
            penalty += 16
            reasons.add(String.format(Locale.US, "Overbought momentum: RSI-14 is %.0f (pullback likely)", rsi7))
        } else if ((rsi7 ?: 50.0) <= 30.0) {
            reasons.add(String.format(Locale.US, "Oversold: RSI-14 is %.0f (bounce or falling knife)", rsi7))
        }

        if (bbPercentB >= 0.98) {
            penalty += 10
            reasons.add(String.format(Locale.US, "Above upper Bollinger band (%%B=%.2f)", bbPercentB))
        }

        if (isFalling) {
            penalty += 34
            reasons.add(String.format(Locale.US, "Downtrend: %.1f%%/day slope over 7d", slope7))
        }

        if (spreadRatio != null && spreadRatio >= 2.4 && currentSpreadPct >= 2.5) {
            penalty += 16
            reasons.add(String.format(Locale.US, "Abnormal spread: %.1f× wider than 7d median (may snap back)", spreadRatio))
        }

        if (thinPump) {
            penalty += 12
            reasons.add("Price jumped without strong supporting volume")
        }

        if (sellPressure >= 0.68) {
            penalty += 8
            reasons.add(String.format(Locale.US, "Heavy instant-sell dumping (%.0f%% sell-side flow)", sellPressure * 100.0))
        }

        if (isVolatile) {
            penalty += 14
            reasons.add(String.format(Locale.US, "High volatility: %.1f%%/day swings over 7d", vol7))
        }

        if (reasons.isEmpty()) {
            reasons.add(String.format(Locale.US, "Stable vs 7d/30d median (Z7=%.1f, RSI %.0f)", z7, rsi7 ?: 50.0))
            if (regime == MarketRegime.RANGE_BOUND) {
                reasons.add(String.format(Locale.US, "Range-bound channel ideal for flipping (vol %.1f%%/d)", vol7))
            } else if (regime == MarketRegime.UPTREND) {
                reasons.add(String.format(Locale.US, "Healthy uptrend (+%.1f%%/d over 7d)", slope7))
            }
        }

        val verdict = when {
            isSpikeTop || (riskScore >= 72 && pct7 >= 3.0) -> TradeVerdict.AVOID_SPIKE
            isFalling && (riskScore >= 50 || slope7 <= -2.0) -> TradeVerdict.AVOID_FALLING
            isCrashDip -> TradeVerdict.CAUTION
            riskScore >= 48 || penalty >= 24 -> TradeVerdict.CAUTION
            riskScore <= 26 && regime in setOf(MarketRegime.RANGE_BOUND, MarketRegime.UPTREND) -> TradeVerdict.STRONG_FLIP
            else -> TradeVerdict.GOOD_FLIP
        }

        // Safe buy/sell target anchored conservatively to 7d/30d baseline on spikes
        val anchorMid = min(med7, med30 * 1.03)
        val safeBuy = if (isSpikeTop || pct7 >= 4.0) {
            min(item.low, (anchorMid * 0.995).roundToLong()).coerceAtLeast(1L)
        } else {
            GeMath.suggestBuyPrice(item)
        }
        val safeSell = if (isSpikeTop || pct7 >= 4.0) {
            min(item.high, (med7 * 1.015).roundToLong()).coerceAtLeast(safeBuy + 1L)
        } else {
            GeMath.suggestSellPrice(item)
        }

        return TechnicalReport(
            hasDeepHistory = true,
            points7d = pts7d.size,
            points30d = pts30d.size,
            points90d = pts90d.size,
            median7d = med7,
            median30d = med30,
            sma7d = sma7,
            sma30d = sma30,
            ema24h = ema24h,
            ema7d = ema7,
            madZ7d = z7,
            madZ30d = z30,
            pctVs7dMedian = pct7,
            pctVs30dMedian = pct30,
            percentile7d = pctile7,
            percentile30d = pctile30,
            rsi14_7d = rsi7,
            rsi14_30d = rsi30,
            bbPercentB = bbPercentB,
            bbUpper = bbUpper,
            bbLower = bbLower,
            slope7dPctPerDay = slope7,
            slope30dPctPerDay = slope30,
            volatility7dPct = vol7,
            volatility30dPct = vol30,
            medianSpread7dPct = medSpread7,
            spreadRatioVs7d = spreadRatio,
            volumeZScore = volZ,
            sellPressureRatio = sellPressure,
            meanReversionDownProb = pDown,
            riskScore = riskScore,
            regime = regime,
            verdict = verdict,
            safeBuyPrice = safeBuy,
            safeSellPrice = safeSell,
            scorePenalty = penalty.coerceIn(0, 80),
            reasons = reasons
        )
    }

    /**
     * Lightweight intraday spike detector using bulk /1h, /6h, /24h averages across all 500 items
     * while deep 7d/30d timeseries history is still syncing.
     */
    private fun analyzeIntradayOnly(
        item: FlipItem,
        currentMid: Double,
        sellPressure: Double
    ): TechnicalReport {
        val avg6 = averageMid(item.avg6hLow, item.avg6hHigh)
        val avg24 = averageMid(item.avg24hLow, item.avg24hHigh)
        val baseline = when {
            avg24 > 0.0 -> avg24
            avg6 > 0.0 -> avg6
            else -> currentMid
        }
        val pctVs24 = if (baseline > 0.0 && currentMid > 0.0) {
            ((currentMid - baseline) / baseline) * 100.0
        } else 0.0

        val intradaySpike = avg24 > 0.0 && pctVs24 >= 5.0
        val intradayDrop = avg24 > 0.0 && pctVs24 <= -5.0

        val reasons = ArrayList<String>(3)
        var penalty = 0
        val regime: MarketRegime
        val verdict: TradeVerdict
        val risk: Int

        when {
            intradaySpike -> {
                penalty = 38
                regime = MarketRegime.SPIKE_TOP
                verdict = TradeVerdict.AVOID_SPIKE
                risk = 74
                reasons.add(String.format(Locale.US, "Intraday spike: +%.1f%% above 24h average", pctVs24))
                reasons.add("Open Simulator to load full 7d/30d chart before buying")
            }
            intradayDrop -> {
                penalty = 24
                regime = MarketRegime.DOWNTREND
                verdict = TradeVerdict.CAUTION
                risk = 62
                reasons.add(String.format(Locale.US, "Dropping: %.1f%% below 24h average", pctVs24))
                reasons.add("Open Simulator to verify 7d/30d support level")
            }
            else -> {
                regime = MarketRegime.NO_HISTORY
                verdict = TradeVerdict.WAIT_DATA
                risk = 38
                reasons.add("Using 24h snapshot — open Simulator for full 7d/30d/90d TA")
            }
        }

        val safeBuy = if (intradaySpike && avg24 > 0.0) min(item.low, avg24.roundToLong()).coerceAtLeast(1L)
        else GeMath.suggestBuyPrice(item)
        val safeSell = GeMath.suggestSellPrice(item)

        return TechnicalReport(
            hasDeepHistory = false,
            points7d = 0,
            points30d = 0,
            points90d = 0,
            median7d = avg24.takeIf { it > 0.0 },
            median30d = null,
            sma7d = avg6.takeIf { it > 0.0 },
            sma30d = null,
            ema24h = avg24.takeIf { it > 0.0 },
            ema7d = null,
            madZ7d = pctVs24 / 2.5,
            madZ30d = 0.0,
            pctVs7dMedian = pctVs24,
            pctVs30dMedian = 0.0,
            percentile7d = null,
            percentile30d = null,
            rsi14_7d = null,
            rsi14_30d = null,
            bbPercentB = null,
            bbUpper = null,
            bbLower = null,
            slope7dPctPerDay = 0.0,
            slope30dPctPerDay = 0.0,
            volatility7dPct = 0.0,
            volatility30dPct = 0.0,
            medianSpread7dPct = null,
            spreadRatioVs7d = null,
            volumeZScore = 0.0,
            sellPressureRatio = sellPressure,
            meanReversionDownProb = risk / 100.0,
            riskScore = risk,
            regime = regime,
            verdict = verdict,
            safeBuyPrice = safeBuy,
            safeSellPrice = safeSell,
            scorePenalty = penalty,
            reasons = reasons
        )
    }

    private fun averageMid(low: Long, high: Long): Double = when {
        low > 0L && high > 0L -> (low + high) / 2.0
        high > 0L -> high.toDouble()
        low > 0L -> low.toDouble()
        else -> 0.0
    }

    private fun sigmoid(x: Double): Double = 1.0 / (1.0 + exp(-x))

    fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val n = sorted.size
        return if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0
    }

    fun mean(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        var sum = 0.0
        for (v in values) sum += v
        return sum / values.size.toDouble()
    }

    fun mad(values: List<Double>, med: Double): Double {
        if (values.isEmpty()) return 0.0
        return median(values.map { abs(it - med) })
    }

    fun modifiedZScore(value: Double, med: Double, madVal: Double): Double {
        if (madVal <= 0.0) return 0.0
        return 0.6745 * (value - med) / madVal
    }

    fun stdDev(values: List<Double>, m: Double): Double {
        if (values.size < 2) return 0.0
        var sumSq = 0.0
        for (v in values) {
            val d = v - m
            sumSq += d * d
        }
        return sqrt(sumSq / (values.size - 1).toDouble())
    }

    fun ema(values: List<Double>, period: Int): Double {
        if (values.isEmpty()) return 0.0
        val k = 2.0 / (period.coerceAtLeast(1) + 1.0)
        var e = values.first()
        for (i in 1 until values.size) {
            e = values[i] * k + e * (1.0 - k)
        }
        return e
    }

    fun percentileRank(values: List<Double>, target: Double): Double {
        if (values.isEmpty()) return 0.5
        val belowOrEq = values.count { it <= target }
        return (belowOrEq.toDouble() / values.size.toDouble()).coerceIn(0.0, 1.0)
    }

    /** Wilder-smoothed RSI-14. Returns null if fewer than 6 price deltas exist. */
    fun rsi14(closes: List<Double>): Double? {
        if (closes.size < 7) return null
        val period = min(14, closes.size - 1)
        var avgGain = 0.0
        var avgLoss = 0.0
        for (i in 1..period) {
            val diff = closes[i] - closes[i - 1]
            if (diff > 0.0) avgGain += diff else avgLoss += -diff
        }
        avgGain /= period.toDouble()
        avgLoss /= period.toDouble()
        for (i in period + 1 until closes.size) {
            val diff = closes[i] - closes[i - 1]
            val gain = if (diff > 0.0) diff else 0.0
            val loss = if (diff < 0.0) -diff else 0.0
            avgGain = (avgGain * (period - 1) + gain) / period.toDouble()
            avgLoss = (avgLoss * (period - 1) + loss) / period.toDouble()
        }
        if (avgLoss <= 0.0) return if (avgGain <= 0.0) 50.0 else 100.0
        val rs = avgGain / avgLoss
        return (100.0 - (100.0 / (1.0 + rs))).coerceIn(0.0, 100.0)
    }

    /** Ordinary least-squares trend slope normalized as % change per day. */
    fun linearSlopePctPerDay(values: List<Double>, periodsPerDay: Double): Double {
        val n = values.size
        if (n < 4) return 0.0
        val xMean = (n - 1) / 2.0
        val yMean = mean(values)
        if (yMean <= 0.0) return 0.0
        var num = 0.0
        var den = 0.0
        for (i in 0 until n) {
            val dx = i - xMean
            num += dx * (values[i] - yMean)
            den += dx * dx
        }
        if (den <= 0.0) return 0.0
        val slopePerPeriod = num / den
        return (slopePerPeriod / yMean) * 100.0 * periodsPerDay
    }

    /** Realized daily volatility (%) from period log/simple returns. */
    fun realizedVolPctPerDay(values: List<Double>, periodsPerDay: Double): Double {
        if (values.size < 4) return 0.0
        val returns = ArrayList<Double>(values.size - 1)
        for (i in 1 until values.size) {
            val prev = values[i - 1]
            if (prev > 0.0) {
                returns.add(((values[i] - prev) / prev) * 100.0)
            }
        }
        if (returns.size < 2) return 0.0
        val m = mean(returns)
        return stdDev(returns, m) * sqrt(periodsPerDay)
    }

    /**
     * Computes per-point Modified Z-Score flags for highlighting spike anomaly dots on charts.
     */
    fun detectChartSpikes(points: List<PricePoint>): Set<Int> {
        val mids = points.mapNotNull { it.midpoint }
        if (mids.size < 10) return emptySet()
        val med = median(mids)
        val madVal = max(mad(mids, med), med * 0.008)
        val spikes = HashSet<Int>()
        for (i in points.indices) {
            val m = points[i].midpoint ?: continue
            val z = modifiedZScore(m, med, madVal)
            if (z >= 2.4) spikes.add(i)
        }
        return spikes
    }
}
