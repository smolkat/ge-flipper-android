package com.smolkat.geflipper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeMathTest {

    @Test
    fun geTaxExemptAndThreshold() {
        assertEquals(0L, GeMath.calcGeTax(0L))
        assertEquals(0L, GeMath.calcGeTax(49L))
        assertEquals(1L, GeMath.calcGeTax(50L))
        assertEquals(1L, GeMath.calcGeTax(99L))
        assertEquals(2L, GeMath.calcGeTax(100L))
        assertEquals(3L, GeMath.calcGeTax(159L))
        assertEquals(0L, GeMath.calcGeTax(10_000_000L, taxExempt = true))
    }

    @Test
    fun geTaxCapAtFiveMillion() {
        assertEquals(4_999_999L, GeMath.calcGeTax(249_999_999L))
        assertEquals(5_000_000L, GeMath.calcGeTax(250_000_000L))
        assertEquals(5_000_000L, GeMath.calcGeTax(1_500_000_000L))
    }

    @Test
    fun breakEvenSellIsExactMinimum() {
        val testPrices = listOf(0L, 1L, 48L, 49L, 50L, 98L, 99L, 154L, 1_000L, 49_000L, 1_234_567L, 245_000_000L, 250_000_000L)
        for (buy in testPrices) {
            val be = GeMath.calcBreakEvenSell(buy)
            assertTrue("Break-even $be must cover $buy", be - GeMath.calcGeTax(be) >= buy)
            if (be > 0L) {
                val below = be - 1L
                assertTrue("Below break-even $below must NOT cover $buy", below - GeMath.calcGeTax(below) < buy)
            }
        }
        assertEquals(5_000_000L, GeMath.calcBreakEvenSell(5_000_000L, taxExempt = true))
    }

    @Test
    fun parseGpShorthand() {
        assertEquals(11_000_000L, GeMath.parseGpInput("11m"))
        assertEquals(2_500_000L, GeMath.parseGpInput("2.5M"))
        assertEquals(500_000L, GeMath.parseGpInput("500k"))
        assertEquals(1_250_000L, GeMath.parseGpInput("1,250,000"))
        assertEquals(1_200_000_000L, GeMath.parseGpInput("1.2b"))
        assertEquals(154L, GeMath.parseGpInput("154 gp"))
        assertNull(GeMath.parseGpInput("abc"))
        assertNull(GeMath.parseGpInput(""))
    }

    @Test
    fun formatCompactAndCountdown() {
        assertEquals("1.38M", GeMath.formatCompact(1_375_000L))
        assertEquals("12.5M", GeMath.formatCompact(12_500_000L))
        assertEquals("150K", GeMath.formatCompact(150_000L))
        assertEquals("12.4K", GeMath.formatCompact(12_400L))
        assertEquals("3h 59m", GeMath.formatCountdownMs(3L * 3600_000L + 59L * 60_000L))
        assertEquals("Ready", GeMath.formatCountdownMs(0L))
    }

    @Test
    fun fillTimeAggressionOrdering() {
        val cb = DefaultItems.SNAPSHOT.first { it.id == 2 }
        val patient = GeMath.estimateOrderFill(cb, 5000, isBuy = true, customPrice = cb.low - 10L)
        val normal = GeMath.estimateOrderFill(cb, 5000, isBuy = true, customPrice = cb.low)
        val aggressive = GeMath.estimateOrderFill(cb, 5000, isBuy = true, customPrice = cb.high)

        assertTrue(aggressive.hours < normal.hours)
        assertTrue(normal.hours < patient.hours)
    }

    @Test
    fun flipScoreReturnsZeroForLosses() {
        assertEquals(0, GeMath.computeFlipScore(netMargin = 0L, roiPct = 0.0, maxProfit = 0L, roundTripHours = 0.5, totalVol24h = 10_000_000L, isStale = false, spreadPct = 1.0))
        assertEquals(0, GeMath.computeFlipScore(netMargin = -5L, roiPct = -1.0, maxProfit = -5000L, roundTripHours = 0.5, totalVol24h = 10_000_000L, isStale = false, spreadPct = 1.0))
        val good = GeMath.computeFlipScore(netMargin = 50L, roiPct = 2.5, maxProfit = 500_000L, roundTripHours = 0.8, totalVol24h = 2_000_000L, isStale = false, spreadPct = 2.5)
        assertTrue("Expected solid flip score > 60, got $good", good > 60)
    }
}
