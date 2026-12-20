package com.smolkat.geflipper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TechnicalAnalysisTest {

    private fun buildHistory(
        itemId: Int,
        hourlyMids: List<Long>,
        sixHourlyMids: List<Long>,
        spread: Long = 4L,
        vol: Long = 50_000L
    ): ItemHistory {
        val baseTs = 1_700_000_000L
        val hourly = hourlyMids.mapIndexed { idx, m ->
            PricePoint(baseTs + idx * 3600L, m - spread / 2L, m + spread / 2L, vol, vol)
        }
        val sixH = sixHourlyMids.mapIndexed { idx, m ->
            PricePoint(baseTs + idx * 21600L, m - spread / 2L, m + spread / 2L, vol * 6L, vol * 6L)
        }
        return ItemHistory(itemId, System.currentTimeMillis(), hourly, sixH)
    }

    @Test
    fun detectsRuneDartStyleSevenDaySpikeTrap() {
        // Stable ~240 GP for 30 days, then spikes sharply to 292-304 GP on the last day
        val sixH = List(116) { i -> 240L + ((i % 3) - 1) } + listOf(255L, 272L, 288L, 298L)
        val hourly = List(156) { i -> 240L + ((i % 3) - 1) } + listOf(244L, 249L, 255L, 261L, 268L, 275L, 281L, 286L, 290L, 294L, 297L, 300L)
        val runeDart = FlipItem(
            id = 811, name = "Rune dart", category = ItemCategory.AMMO, limit = 11000,
            low = 292L, high = 308L,
            vol1hLow = 40000L, vol1hHigh = 25000L, vol24hLow = 890000L, vol24hHigh = 950000L
        )
        val hist = buildHistory(811, hourly, sixH)
        val report = TechnicalAnalysis.analyze(runeDart, hist)

        assertTrue("Expected deep history", report.hasDeepHistory)
        assertEquals(MarketRegime.SPIKE_TOP, report.regime)
        assertEquals(TradeVerdict.AVOID_SPIKE, report.verdict)
        assertTrue("Expected high MAD Z-score > 2.2, got ${report.madZ7d}", report.madZ7d > 2.2)
        assertTrue("Expected overbought RSI > 70, got ${report.rsi14_7d}", (report.rsi14_7d ?: 0.0) > 70.0)
        assertTrue("Expected high risk >= 70, got ${report.riskScore}", report.riskScore >= 70)
        assertTrue("Safe buy ${report.safeBuyPrice} must sit far below spiked low ${runeDart.low}", report.safeBuyPrice < runeDart.low)
        assertTrue("Expected heavy score penalty >= 50, got ${report.scorePenalty}", report.scorePenalty >= 50)
    }

    @Test
    fun detectsFallingKnifeDowntrend() {
        // Steady decline from 1000 -> 780 across 7d and 30d
        val hourly = List(168) { i -> 1000L - (i * 1.2).toLong() }
        val sixH = List(120) { i -> 1080L - (i * 2.5).toLong() }
        val item = FlipItem(
            id = 9999, name = "Falling Item", category = ItemCategory.GEAR, limit = 50,
            low = 785L, high = 815L,
            vol1hLow = 80L, vol1hHigh = 30L, vol24hLow = 1600L, vol24hHigh = 600L
        )
        val report = TechnicalAnalysis.analyze(item, buildHistory(9999, hourly, sixH, spread = 12L, vol = 60L))
        assertEquals(MarketRegime.DOWNTREND, report.regime)
        assertEquals(TradeVerdict.AVOID_FALLING, report.verdict)
        assertTrue("Expected negative slope, got ${report.slope7dPctPerDay}", report.slope7dPctPerDay < -1.2)
    }

    @Test
    fun rewardsStableRangeBoundFlipAndBeatsSpikeInTopPick() {
        val stableHourly = List(168) { i -> 740L + if (i % 4 < 2) 3L else -3L }
        val stableSixH = List(120) { i -> 740L + if (i % 4 < 2) 4L else -4L }
        val stable = FlipItem(
            id = 385, name = "Shark", category = ItemCategory.FOOD, limit = 10000,
            low = 728L, high = 752L,
            vol1hLow = 45000L, vol1hHigh = 45000L, vol24hLow = 1000000L, vol24hHigh = 1000000L
        )
        val stableRep = TechnicalAnalysis.analyze(stable, buildHistory(385, stableHourly, stableSixH, spread = 24L))
        assertEquals(MarketRegime.RANGE_BOUND, stableRep.regime)
        assertEquals(TradeVerdict.STRONG_FLIP, stableRep.verdict)
        assertTrue("Expected low risk < 30, got ${stableRep.riskScore}", stableRep.riskScore < 30)

        // Compare top pick against spiked Rune dart (even with huge apparent margin)
        val spikeHourly = List(156) { 240L } + List(12) { i -> 245L + i * 5L }
        val spikeSixH = List(116) { 240L } + listOf(260L, 280L, 295L, 305L)
        val spiked = FlipItem(
            id = 811, name = "Rune dart", category = ItemCategory.AMMO, limit = 11000,
            low = 295L, high = 325L,
            vol1hLow = 50000L, vol1hHigh = 50000L, vol24hLow = 1000000L, vol24hHigh = 1000000L
        )
        val now = 1_700_000_000_000L
        val aStable = GeMath.analyzeItem(stable, null, now, false, null, buildHistory(385, stableHourly, stableSixH, spread = 24L))
        val aSpike = GeMath.analyzeItem(spiked, null, now, false, null, buildHistory(811, spikeHourly, spikeSixH))

        assertTrue("Stable score ${aStable.flipScore} must beat spiked score ${aSpike.flipScore}", aStable.flipScore > aSpike.flipScore)
        val top = GeMath.pickTopOpportunity(listOf(aSpike, aStable))
        assertNotNull(top)
        assertEquals(stable.id, top!!.item.id)
    }

    @Test
    fun intradayFallbackCatchesSharpSpikeWithoutHistory() {
        val item = FlipItem(
            id = 811, name = "Rune dart", category = ItemCategory.AMMO, limit = 11000,
            low = 285L, high = 299L,
            vol1hLow = 20000L, vol1hHigh = 20000L, vol24hLow = 800000L, vol24hHigh = 800000L,
            avg24hLow = 245L, avg24hHigh = 252L
        )
        val report = TechnicalAnalysis.analyze(item, history = null)
        assertEquals(TradeVerdict.AVOID_SPIKE, report.verdict)
        assertEquals(MarketRegime.SPIKE_TOP, report.regime)
        assertTrue(report.safeBuyPrice < item.low)
    }

    @Test
    fun detectChartSpikesFlagsOnlyOutliers() {
        val pts = (0 until 30).map { i ->
            val mid = if (i == 22 || i == 23) 310L else 240L + (i % 3)
            PricePoint(1_700_000_000L + i * 3600L, mid - 2L, mid + 2L, 10_000L, 10_000L)
        }
        val spikes = TechnicalAnalysis.detectChartSpikes(pts)
        assertTrue(22 in spikes)
        assertTrue(23 in spikes)
        assertTrue(5 !in spikes)
    }
}
