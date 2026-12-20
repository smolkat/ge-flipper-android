package com.smolkat.geflipper.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.smolkat.geflipper.core.AnalyzedItem
import com.smolkat.geflipper.core.AppSettings
import com.smolkat.geflipper.core.FilterState
import com.smolkat.geflipper.core.FlipItem
import com.smolkat.geflipper.core.FlipRecord
import com.smolkat.geflipper.core.GeMath
import com.smolkat.geflipper.core.GeSlot
import com.smolkat.geflipper.core.ItemCategory
import com.smolkat.geflipper.core.ItemHistory
import com.smolkat.geflipper.core.LimitEntry
import com.smolkat.geflipper.core.SlotStatus
import com.smolkat.geflipper.core.WikiMappingItem
import com.smolkat.geflipper.receiver.LimitResetReceiver
import java.util.UUID
import java.util.concurrent.Executors

enum class SyncStatus {
    SNAPSHOT,
    SYNCING,
    LIVE,
    OFFLINE
}

class FlipController(private val appContext: Context) {
    private val store = FlipStore(appContext)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val taExecutor = Executors.newSingleThreadExecutor()
    private val listeners = ArrayList<() -> Unit>()

    var settings: AppSettings = store.loadSettings()
        private set
    var items: List<FlipItem> = store.loadItems()
        private set
    var favorites: Set<Int> = store.loadFavorites()
        private set
    var limits: Map<Int, LimitEntry> = store.loadLimits()
        private set
    var slots: List<GeSlot> = store.loadSlots()
        private set
    var ledger: List<FlipRecord> = store.loadLedger()
        private set
    var mappingCache: List<WikiMappingItem> = store.loadMappingCache()
        private set
    var historyMap: Map<Int, ItemHistory> = store.loadHistoryCache()
        private set
    private val inFlightHistoryIds = HashSet<Int>()
    @Volatile
    private var taScanRunning = false
    var taScanStatus: String = ""
        private set

    var filter: FilterState = FilterState()
        private set
    var selectedItemId: Int = items.firstOrNull()?.id ?: 2
        private set

    var lastSyncMillis: Long = store.loadLastSyncMillis()
        private set
    var latestRefTimeSec: Long? = store.loadLatestRefTimeSec()
        private set
    var syncStatus: SyncStatus = if (lastSyncMillis > 0L) SyncStatus.LIVE else SyncStatus.SNAPSHOT
        private set
    var lastSyncMessage: String = if (lastSyncMillis > 0L) "Cached live data" else "Built-in snapshot"
        private set
    var mappingLoading: Boolean = false
        private set

    private var lastAnalyzed: List<AnalyzedItem> = emptyList()

    init {
        recompute()
    }

    fun addListener(listener: () -> Unit) {
        if (listener !in listeners) listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        mainHandler.post {
            recompute()
            for (l in ArrayList(listeners)) {
                l()
            }
        }
    }

    fun recompute(): List<AnalyzedItem> {
        val now = System.currentTimeMillis()
        // Auto-expire finished 4h limit timers
        val activeLimits = limits.filterValues { it.resetAtMillis > now }
        if (activeLimits.size != limits.size) {
            limits = activeLimits
            store.saveLimits(limits)
        }
        val list = items.map { item ->
            GeMath.analyzeItem(
                item = item,
                limitResetAtMillis = limits[item.id]?.resetAtMillis,
                nowMillis = now,
                isFavorite = item.id in favorites,
                latestRefTimeSec = latestRefTimeSec,
                history = historyMap[item.id]
            )
        }
        lastAnalyzed = list
        return list
    }

    fun getAnalyzedItems(): List<AnalyzedItem> = lastAnalyzed

    fun getFilteredItems(): List<AnalyzedItem> = GeMath.filterAndSort(lastAnalyzed, filter, settings)

    fun getSelectedAnalyzed(): AnalyzedItem? =
        lastAnalyzed.firstOrNull { it.item.id == selectedItemId } ?: lastAnalyzed.firstOrNull()

    fun getTopOpportunity(): AnalyzedItem? = GeMath.pickTopOpportunity(getFilteredItems())

    fun selectItem(itemId: Int) {
        selectedItemId = itemId
        notifyListeners()
    }

    fun updateFilter(transform: (FilterState) -> FilterState) {
        filter = transform(filter)
        notifyListeners()
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        settings = transform(settings)
        store.saveSettings(settings)
        notifyListeners()
    }

    fun toggleFavorite(itemId: Int) {
        favorites = if (itemId in favorites) favorites - itemId else favorites + itemId
        store.saveFavorites(favorites)
        notifyListeners()
    }

    fun markLimitHit(itemId: Int, itemName: String) {
        val resetAt = System.currentTimeMillis() + GeMath.FOUR_HOURS_MS
        limits = limits + (itemId to LimitEntry(itemId, itemName, resetAt))
        store.saveLimits(limits)
        if (settings.limitNotifications) {
            scheduleLimitAlarm(itemId, itemName, resetAt)
        }
        notifyListeners()
    }

    fun clearLimit(itemId: Int) {
        limits = limits - itemId
        store.saveLimits(limits)
        cancelLimitAlarm(itemId)
        notifyListeners()
    }

    fun clearAllLimits() {
        limits.keys.forEach { cancelLimitAlarm(it) }
        limits = emptyMap()
        store.saveLimits(limits)
        notifyListeners()
    }

    fun getActiveSlotForItem(itemId: Int): GeSlot? =
        slots.firstOrNull { it.itemId == itemId }

    fun getActiveSlotsByItem(): Map<Int, GeSlot> {
        val map = HashMap<Int, GeSlot>(slots.size)
        for (s in slots) {
            if (s.itemId !in map) map[s.itemId] = s
        }
        return map
    }

    fun getLiveItem(itemId: Int): FlipItem? =
        items.firstOrNull { it.id == itemId }

    fun updateSlotPrices(slotId: String, buyPrice: Long, targetSellPrice: Long, qty: Int) {
        slots = slots.map { s ->
            if (s.slotId != slotId) s
            else s.copy(
                buyPrice = buyPrice.coerceAtLeast(1L),
                targetSellPrice = targetSellPrice.coerceAtLeast(1L),
                qty = qty.coerceAtLeast(1)
            )
        }
        store.saveSlots(slots)
        notifyListeners()
    }

    fun addOrUpdateSlot(
        itemId: Int,
        itemName: String,
        qty: Int,
        buyPrice: Long,
        targetSellPrice: Long,
        taxExempt: Boolean
    ): Boolean {
        if (slots.size >= settings.maxSlots) return false
        val newSlot = GeSlot(
            slotId = UUID.randomUUID().toString(),
            itemId = itemId,
            itemName = itemName,
            qty = qty.coerceAtLeast(1),
            buyPrice = buyPrice.coerceAtLeast(1L),
            targetSellPrice = targetSellPrice.coerceAtLeast(1L),
            status = SlotStatus.BUYING,
            startedAtMillis = System.currentTimeMillis(),
            taxExempt = taxExempt
        )
        slots = listOf(newSlot) + slots
        store.saveSlots(slots)
        notifyListeners()
        return true
    }

    fun advanceSlotStatus(slotId: String) {
        slots = slots.map { s ->
            if (s.slotId != slotId) s
            else {
                val next = when (s.status) {
                    SlotStatus.BUYING -> SlotStatus.SELLING
                    SlotStatus.SELLING -> SlotStatus.READY
                    SlotStatus.READY -> SlotStatus.READY
                }
                s.copy(status = next)
            }
        }
        store.saveSlots(slots)
        notifyListeners()
    }

    fun removeSlot(slotId: String) {
        slots = slots.filterNot { it.slotId == slotId }
        store.saveSlots(slots)
        notifyListeners()
    }

    fun completeSlot(slotId: String, actualSellPrice: Long, actualQty: Int) {
        val slot = slots.firstOrNull { it.slotId == slotId } ?: return
        val qty = actualQty.coerceAtLeast(1)
        val taxPerUnit = GeMath.calcGeTax(actualSellPrice, slot.taxExempt)
        val totalTax = taxPerUnit * qty.toLong()
        val netProfit = (actualSellPrice - taxPerUnit - slot.buyPrice) * qty.toLong()

        val record = FlipRecord(
            id = UUID.randomUUID().toString(),
            itemId = slot.itemId,
            itemName = slot.itemName,
            qty = qty,
            buyPrice = slot.buyPrice,
            sellPrice = actualSellPrice,
            taxPaid = totalTax,
            netProfit = netProfit,
            completedAtMillis = System.currentTimeMillis()
        )
        ledger = listOf(record) + ledger
        slots = slots.filterNot { it.slotId == slotId }
        store.saveLedger(ledger)
        store.saveSlots(slots)
        notifyListeners()
    }

    fun deleteLedgerRecord(recordId: String) {
        ledger = ledger.filterNot { it.id == recordId }
        store.saveLedger(ledger)
        notifyListeners()
    }

    fun clearLedger() {
        ledger = emptyList()
        store.saveLedger(ledger)
        notifyListeners()
    }

    fun lockedCapitalGp(): Long = slots.sumOf { it.invested }
    fun freeCapitalGp(): Long = (settings.capitalGp - lockedCapitalGp()).coerceAtLeast(0L)

    fun addCustomItem(mapping: WikiMappingItem): Boolean {
        if (items.any { it.id == mapping.id }) {
            selectItem(mapping.id)
            return false
        }
        val newItem = FlipItem(
            id = mapping.id,
            name = mapping.name,
            category = ItemCategory.CUSTOM,
            limit = mapping.limit.coerceAtLeast(1),
            low = 0L,
            high = 0L,
            vol1hLow = 0L,
            vol1hHigh = 0L,
            vol24hLow = 0L,
            vol24hHigh = 0L,
            isCustom = true
        )
        items = listOf(newItem) + items
        store.saveItems(items)
        selectedItemId = newItem.id
        notifyListeners()
        syncMarket()
        return true
    }

    fun removeCustomItem(itemId: Int) {
        val target = items.firstOrNull { it.id == itemId } ?: return
        if (!target.isCustom) return
        items = items.filterNot { it.id == itemId }
        store.saveItems(items)
        if (selectedItemId == itemId) {
            selectedItemId = items.firstOrNull()?.id ?: 2
        }
        notifyListeners()
    }

    fun syncMarket(onDone: ((Boolean, String) -> Unit)? = null) {
        if (syncStatus == SyncStatus.SYNCING) return
        syncStatus = SyncStatus.SYNCING
        lastSyncMessage = "Syncing Wiki API…"
        notifyListeners()

        val snapshot = items
        executor.execute {
            try {
                val res = WikiApiClient.fetchMarketUpdate(snapshot)
                val now = System.currentTimeMillis()
                mainHandler.post {
                    // Merge updates onto current items (preserving any items added while syncing)
                    val updatedMap = res.items.associateBy { it.id }
                    items = items.map { updatedMap[it.id] ?: it }
                    lastSyncMillis = now
                    if (res.latestRefTimeSec != null) {
                        latestRefTimeSec = res.latestRefTimeSec
                    }
                    syncStatus = SyncStatus.LIVE
                    lastSyncMessage = "Live (${res.updatedCount} items)"
                    store.saveItems(items)
                    store.saveSyncMeta(lastSyncMillis, latestRefTimeSec)
                    notifyListeners()
                    onDone?.invoke(true, lastSyncMessage)
                    scanTopCandidatesHistory()
                }
            } catch (e: Exception) {
                mainHandler.post {
                    syncStatus = SyncStatus.OFFLINE
                    lastSyncMessage = "Offline • using cached prices"
                    notifyListeners()
                    onDone?.invoke(false, e.message ?: "Network error")
                }
            }
        }
    }

    fun getHistoryForItem(itemId: Int): ItemHistory? = historyMap[itemId]

    fun isHistoryLoading(itemId: Int): Boolean = itemId in inFlightHistoryIds

    fun ensureHistoryForItem(itemId: Int, force: Boolean = false) {
        val existing = historyMap[itemId]
        val now = System.currentTimeMillis()
        if (!force && existing != null && (now - existing.fetchedAtMillis) < HISTORY_TTL_MS) {
            return
        }
        if (itemId in inFlightHistoryIds) return
        inFlightHistoryIds.add(itemId)
        notifyListeners()

        taExecutor.execute {
            try {
                val fetched = WikiApiClient.fetchItemHistory(itemId)
                mainHandler.post {
                    inFlightHistoryIds.remove(itemId)
                    if (fetched.hourly.isNotEmpty() || fetched.sixHourly.isNotEmpty()) {
                        historyMap = historyMap + (itemId to fetched)
                        store.saveItemHistory(fetched)
                    }
                    notifyListeners()
                }
            } catch (_: Exception) {
                mainHandler.post {
                    inFlightHistoryIds.remove(itemId)
                    notifyListeners()
                }
            }
        }
    }

    /**
     * Politely enriches 7d/30d/90d timeseries for the top Market candidates, favorites,
     * and active GE slots so spike traps are caught and demoted on the Market screen automatically.
     */
    fun scanTopCandidatesHistory(maxItems: Int = 30) {
        if (taScanRunning) return
        val now = System.currentTimeMillis()
        val priorityIds = LinkedHashSet<Int>()
        slots.forEach { priorityIds.add(it.itemId) }
        favorites.forEach { priorityIds.add(it) }
        lastAnalyzed
            .filter { !it.limitReached && it.netMargin > 0L }
            .sortedByDescending { it.rawFlipScore }
            .take(maxItems)
            .forEach { priorityIds.add(it.item.id) }

        val toFetch = priorityIds.filter { id ->
            val h = historyMap[id]
            h == null || (now - h.fetchedAtMillis) >= HISTORY_TTL_MS
        }.take(maxItems)

        if (toFetch.isEmpty()) {
            taScanStatus = "TA ready (${historyMap.size})"
            return
        }

        taScanRunning = true
        taScanStatus = "TA 0/${toFetch.size}"
        notifyListeners()

        taExecutor.execute {
            var done = 0
            try {
                for (id in toFetch) {
                    try {
                        val fetched = WikiApiClient.fetchItemHistory(id)
                        if (fetched.hourly.isNotEmpty() || fetched.sixHourly.isNotEmpty()) {
                            mainHandler.post {
                                historyMap = historyMap + (id to fetched)
                                store.saveItemHistory(fetched)
                            }
                        }
                    } catch (_: Exception) {
                        // Skip transient failures politely and keep scanning
                    }
                    done++
                    val curDone = done
                    if (curDone % 3 == 0 || curDone == toFetch.size) {
                        mainHandler.post {
                            taScanStatus = if (curDone < toFetch.size) "TA $curDone/${toFetch.size}" else "TA ready (${historyMap.size})"
                            notifyListeners()
                        }
                    }
                    try {
                        Thread.sleep(320L)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
            } finally {
                taScanRunning = false
                mainHandler.post {
                    if (taScanStatus.startsWith("TA ") && !taScanStatus.startsWith("TA ready")) {
                        taScanStatus = "TA ready (${historyMap.size})"
                    }
                    notifyListeners()
                }
            }
        }
    }

    fun loadWikiMapping(onResult: (List<WikiMappingItem>, String?) -> Unit) {
        if (mappingCache.isNotEmpty()) {
            onResult(mappingCache, null)
            return
        }
        if (mappingLoading) return
        mappingLoading = true
        executor.execute {
            try {
                val loaded = WikiApiClient.fetchMapping()
                mainHandler.post {
                    mappingCache = loaded
                    mappingLoading = false
                    store.saveMappingCache(loaded)
                    onResult(loaded, null)
                }
            } catch (e: Exception) {
                mainHandler.post {
                    mappingLoading = false
                    onResult(emptyList(), e.message ?: "Failed to load mapping")
                }
            }
        }
    }

    private fun scheduleLimitAlarm(itemId: Int, itemName: String, triggerAtMillis: Long) {
        try {
            val am = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(appContext, LimitResetReceiver::class.java).apply {
                putExtra(LimitResetReceiver.EXTRA_ITEM_ID, itemId)
                putExtra(LimitResetReceiver.EXTRA_ITEM_NAME, itemName)
            }
            val pi = PendingIntent.getBroadcast(
                appContext,
                itemId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (am.canScheduleExactAlarms()) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                }
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        } catch (_: Exception) {
            // Gracefully ignore alarm restriction failures
        }
    }

    private fun cancelLimitAlarm(itemId: Int) {
        try {
            val am = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(appContext, LimitResetReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                appContext,
                itemId,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                am.cancel(pi)
                pi.cancel()
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val HISTORY_TTL_MS: Long = 45L * 60L * 1000L
    }
}
