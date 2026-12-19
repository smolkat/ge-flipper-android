package com.smolkat.geflipper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlipModelsTest {

    @Test
    fun topPickExcludesLimitHitItems() {
        val now = 1_700_000_000_000L
        val analyzed = DefaultItems.SNAPSHOT.map { item ->
            GeMath.analyzeItem(item, limitResetAtMillis = null, nowMillis = now, isFavorite = false, latestRefTimeSec = null)
        }
        val firstTop = GeMath.pickTopOpportunity(analyzed)
        assertNotNull(firstTop)

        val analyzedWithLimit = DefaultItems.SNAPSHOT.map { item ->
            val resetAt = if (item.id == firstTop!!.item.id) now + GeMath.FOUR_HOURS_MS else null
            GeMath.analyzeItem(item, limitResetAtMillis = resetAt, nowMillis = now, isFavorite = false, latestRefTimeSec = null)
        }
        val nextTop = GeMath.pickTopOpportunity(analyzedWithLimit)
        assertNotNull(nextTop)
        assertTrue("Top pick should switch away from limit-hit item", nextTop!!.item.id != firstTop!!.item.id)
    }

    @Test
    fun filterAndSortPushesLimitHitToBottom() {
        val now = 1_700_000_000_000L
        val cb = DefaultItems.SNAPSHOT.first { it.id == 2 }
        val shark = DefaultItems.SNAPSHOT.first { it.id == 385 }
        val analyzed = listOf(
            GeMath.analyzeItem(cb, limitResetAtMillis = now + 60_000L, nowMillis = now, isFavorite = false, latestRefTimeSec = null),
            GeMath.analyzeItem(shark, limitResetAtMillis = null, nowMillis = now, isFavorite = false, latestRefTimeSec = null)
        )
        val sorted = GeMath.filterAndSort(analyzed, FilterState(sortBy = SortOption.SCORE_DESC), AppSettings())
        assertEquals(shark.id, sorted.first().item.id)
        assertEquals(cb.id, sorted.last().item.id)
    }

    @Test
    fun slotBudgetRespectsReserveGp() {
        val settings = AppSettings(capitalGp = 11_000_000L, reserveGp = 3_000_000L, maxSlots = 8)
        assertEquals(8_000_000L, settings.deployableGp)
        assertEquals(1_000_000L, settings.slotBudgetGp)
    }

    @Test
    fun scenariosBuildThreeTiers() {
        val shark = DefaultItems.SNAPSHOT.first { it.id == 385 }
        val scenarios = GeMath.buildScenarios(shark, shark.low, shark.high, 1000, null)
        assertEquals(3, scenarios.size)
        assertTrue(scenarios[0].buyPrice >= scenarios[1].buyPrice)
        assertTrue(scenarios[2].sellPrice >= scenarios[1].sellPrice)
    }

    @Test
    fun defaultSnapshotHas29Items() {
        assertEquals(29, DefaultItems.SNAPSHOT.size)
        assertTrue(DefaultItems.SNAPSHOT.all { it.limit > 0 && it.low > 0L && it.high > 0L })
    }
}
