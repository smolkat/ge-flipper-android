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
        val sorted = GeMath.filterAndSort(analyzed, FilterState(profitableOnly = false, sortBy = SortOption.SCORE_DESC), AppSettings())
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
    fun defaultSnapshotHas500UniqueFlippableItems() {
        val snap = DefaultItems.SNAPSHOT
        assertEquals(500, snap.size)
        assertEquals(500, snap.map { it.id }.toSet().size)
        assertTrue(snap.all { it.name.isNotBlank() && it.limit > 0 && it.low > 0L && it.high >= it.low })
        val cats = snap.map { it.category }.toSet()
        assertTrue(ItemCategory.RUNES in cats)
        assertTrue(ItemCategory.FOOD in cats)
        assertTrue(ItemCategory.POTIONS in cats)
        assertTrue(ItemCategory.AMMO in cats)
        assertTrue(ItemCategory.HERBS in cats)
        assertTrue(ItemCategory.RESOURCES in cats)
        assertTrue(ItemCategory.GEAR in cats)
    }

    @Test
    fun lockedSlotPricesUnaffectedByLiveMarketDelta() {
        val slot = GeSlot(
            slotId = "s1",
            itemId = 385,
            itemName = "Shark",
            qty = 1000,
            buyPrice = 720L,
            targetSellPrice = 760L,
            status = SlotStatus.SELLING,
            startedAtMillis = 1_700_000_000_000L
        )
        assertEquals(734L, slot.breakEvenSell)
        assertEquals(false, slot.isBelowBreakEven)
        val origProfit = slot.expectedProfit

        // Simulate live Wiki prices moving wildly
        val liveMoved = DefaultItems.SNAPSHOT.first { it.id == 385 }.copy(low = 690L, high = 795L)
        val delta = SlotMarketDelta.compute(slot, liveMoved)

        assertEquals(-30L, delta.buyDeltaFromLive)
        assertEquals(35L, delta.sellDeltaFromLive)
        // Locked slot metrics remain strictly identical
        assertEquals(720L, slot.buyPrice)
        assertEquals(760L, slot.targetSellPrice)
        assertEquals(origProfit, slot.expectedProfit)

        val underwater = slot.copy(targetSellPrice = 730L)
        assertTrue(underwater.isBelowBreakEven)
    }
}
