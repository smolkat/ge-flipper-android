package com.smolkat.geflipper.data

import android.content.Context
import android.content.SharedPreferences
import com.smolkat.geflipper.core.AccentPalette
import com.smolkat.geflipper.core.AppSettings
import com.smolkat.geflipper.core.DefaultItems
import com.smolkat.geflipper.core.FlipItem
import com.smolkat.geflipper.core.FlipRecord
import com.smolkat.geflipper.core.GeSlot
import com.smolkat.geflipper.core.ItemCategory
import com.smolkat.geflipper.core.LimitEntry
import com.smolkat.geflipper.core.SlotStatus
import com.smolkat.geflipper.core.ThemeMode
import com.smolkat.geflipper.core.WikiMappingItem
import org.json.JSONArray
import org.json.JSONObject

class FlipStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSettings(): AppSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return AppSettings()
        return try {
            val obj = JSONObject(raw)
            val themeName = obj.optString("themeMode", ThemeMode.DARK.name)
            val accentName = obj.optString("accent", AccentPalette.GOLD.name)
            AppSettings(
                capitalGp = obj.optLong("capitalGp", 11_000_000L).coerceAtLeast(100_000L),
                reserveGp = obj.optLong("reserveGp", 2_000_000L).coerceAtLeast(0L),
                maxSlots = obj.optInt("maxSlots", 8).coerceIn(1, 8),
                autoSyncMinutes = obj.optInt("autoSyncMinutes", 5).coerceIn(0, 60),
                limitNotifications = obj.optBoolean("limitNotifications", true),
                themeMode = ThemeMode.values().firstOrNull { it.name == themeName } ?: ThemeMode.DARK,
                accent = AccentPalette.values().firstOrNull { it.name == accentName } ?: AccentPalette.GOLD
            )
        } catch (_: Exception) {
            AppSettings()
        }
    }

    fun saveSettings(settings: AppSettings) {
        val obj = JSONObject()
            .put("capitalGp", settings.capitalGp)
            .put("reserveGp", settings.reserveGp)
            .put("maxSlots", settings.maxSlots)
            .put("autoSyncMinutes", settings.autoSyncMinutes)
            .put("limitNotifications", settings.limitNotifications)
            .put("themeMode", settings.themeMode.name)
            .put("accent", settings.accent.name)
        prefs.edit().putString(KEY_SETTINGS, obj.toString()).apply()
    }

    fun loadItems(): List<FlipItem> {
        val raw = prefs.getString(KEY_ITEMS, null)
        if (raw == null) {
            prefs.edit().putInt(KEY_SEED_VERSION, DefaultItems.SEED_VERSION).apply()
            return DefaultItems.SNAPSHOT
        }
        return try {
            val arr = JSONArray(raw)
            if (arr.length() == 0) {
                prefs.edit().putInt(KEY_SEED_VERSION, DefaultItems.SEED_VERSION).apply()
                return DefaultItems.SNAPSHOT
            }
            val list = ArrayList<FlipItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val catName = o.optString("category", ItemCategory.CUSTOM.name)
                val cat = ItemCategory.values().firstOrNull { it.name == catName } ?: ItemCategory.CUSTOM
                list.add(
                    FlipItem(
                        id = o.getInt("id"),
                        name = o.getString("name"),
                        category = cat,
                        limit = o.optInt("limit", 1000).coerceAtLeast(1),
                        low = o.optLong("low", 0L).coerceAtLeast(0L),
                        high = o.optLong("high", 0L).coerceAtLeast(0L),
                        vol1hLow = o.optLong("vol1hLow", 0L).coerceAtLeast(0L),
                        vol1hHigh = o.optLong("vol1hHigh", 0L).coerceAtLeast(0L),
                        vol24hLow = o.optLong("vol24hLow", 0L).coerceAtLeast(0L),
                        vol24hHigh = o.optLong("vol24hHigh", 0L).coerceAtLeast(0L),
                        lowTime = if (o.has("lowTime") && !o.isNull("lowTime")) o.optLong("lowTime") else null,
                        highTime = if (o.has("highTime") && !o.isNull("highTime")) o.optLong("highTime") else null,
                        taxExempt = o.optBoolean("taxExempt", false),
                        isCustom = o.optBoolean("isCustom", false)
                    )
                )
            }
            val savedSeed = prefs.getInt(KEY_SEED_VERSION, 1)
            if (savedSeed < DefaultItems.SEED_VERSION) {
                val existingById = list.associateBy { it.id }
                val merged = ArrayList<FlipItem>(DefaultItems.SNAPSHOT.size + list.size)
                // Preserve user custom items first
                list.filter { it.isCustom }.forEach { merged.add(it) }
                // Add all curated defaults, keeping any fresher existing price/volume data
                val defaultIds = HashSet<Int>(DefaultItems.SNAPSHOT.size)
                for (def in DefaultItems.SNAPSHOT) {
                    defaultIds.add(def.id)
                    val prev = existingById[def.id]
                    if (prev != null && !prev.isCustom) {
                        merged.add(def.copy(
                            low = if (prev.low > 0L && (prev.lowTime ?: 0L) > (def.lowTime ?: 0L)) prev.low else def.low,
                            high = if (prev.high > 0L && (prev.highTime ?: 0L) > (def.highTime ?: 0L)) prev.high else def.high,
                            vol1hLow = if ((prev.lowTime ?: 0L) > (def.lowTime ?: 0L)) prev.vol1hLow else def.vol1hLow,
                            vol1hHigh = if ((prev.highTime ?: 0L) > (def.highTime ?: 0L)) prev.vol1hHigh else def.vol1hHigh,
                            vol24hLow = if ((prev.lowTime ?: 0L) > (def.lowTime ?: 0L)) prev.vol24hLow else def.vol24hLow,
                            vol24hHigh = if ((prev.highTime ?: 0L) > (def.highTime ?: 0L)) prev.vol24hHigh else def.vol24hHigh,
                            lowTime = maxOf(prev.lowTime ?: 0L, def.lowTime ?: 0L).takeIf { it > 0L },
                            highTime = maxOf(prev.highTime ?: 0L, def.highTime ?: 0L).takeIf { it > 0L }
                        ))
                    } else if (prev == null) {
                        merged.add(def)
                    }
                }
                // Keep any non-custom legacy items if somehow absent
                list.filter { !it.isCustom && it.id !in defaultIds }.forEach { merged.add(it) }
                saveItems(merged)
                prefs.edit().putInt(KEY_SEED_VERSION, DefaultItems.SEED_VERSION).apply()
                merged
            } else {
                list
            }
        } catch (_: Exception) {
            DefaultItems.SNAPSHOT
        }
    }

    fun saveItems(items: List<FlipItem>) {
        val arr = JSONArray()
        for (item in items) {
            val o = JSONObject()
                .put("id", item.id)
                .put("name", item.name)
                .put("category", item.category.name)
                .put("limit", item.limit)
                .put("low", item.low)
                .put("high", item.high)
                .put("vol1hLow", item.vol1hLow)
                .put("vol1hHigh", item.vol1hHigh)
                .put("vol24hLow", item.vol24hLow)
                .put("vol24hHigh", item.vol24hHigh)
                .put("taxExempt", item.taxExempt)
                .put("isCustom", item.isCustom)
            if (item.lowTime != null) o.put("lowTime", item.lowTime)
            if (item.highTime != null) o.put("highTime", item.highTime)
            arr.put(o)
        }
        prefs.edit().putString(KEY_ITEMS, arr.toString()).apply()
    }

    fun loadLastSyncMillis(): Long = prefs.getLong(KEY_LAST_SYNC_MS, 0L)
    fun loadLatestRefTimeSec(): Long? {
        val v = prefs.getLong(KEY_LATEST_REF_SEC, -1L)
        return if (v > 0L) v else null
    }

    fun saveSyncMeta(lastSyncMillis: Long, latestRefTimeSec: Long?) {
        val editor = prefs.edit().putLong(KEY_LAST_SYNC_MS, lastSyncMillis)
        if (latestRefTimeSec != null && latestRefTimeSec > 0L) {
            editor.putLong(KEY_LATEST_REF_SEC, latestRefTimeSec)
        }
        editor.apply()
    }

    fun loadFavorites(): Set<Int> {
        val raw = prefs.getString(KEY_FAVORITES, null) ?: return emptySet()
        return try {
            val arr = JSONArray(raw)
            val set = HashSet<Int>(arr.length())
            for (i in 0 until arr.length()) {
                set.add(arr.getInt(i))
            }
            set
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun saveFavorites(favs: Set<Int>) {
        val arr = JSONArray()
        favs.forEach { arr.put(it) }
        prefs.edit().putString(KEY_FAVORITES, arr.toString()).apply()
    }

    fun loadLimits(): Map<Int, LimitEntry> {
        val raw = prefs.getString(KEY_LIMITS, null) ?: return emptyMap()
        return try {
            val arr = JSONArray(raw)
            val map = HashMap<Int, LimitEntry>(arr.length())
            val now = System.currentTimeMillis()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val resetAt = o.optLong("resetAtMillis", 0L)
                if (resetAt > now) {
                    val entry = LimitEntry(
                        itemId = o.getInt("itemId"),
                        itemName = o.optString("itemName", "Item"),
                        resetAtMillis = resetAt
                    )
                    map[entry.itemId] = entry
                }
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveLimits(limits: Map<Int, LimitEntry>) {
        val arr = JSONArray()
        for (entry in limits.values) {
            arr.put(
                JSONObject()
                    .put("itemId", entry.itemId)
                    .put("itemName", entry.itemName)
                    .put("resetAtMillis", entry.resetAtMillis)
            )
        }
        prefs.edit().putString(KEY_LIMITS, arr.toString()).apply()
    }

    fun loadSlots(): List<GeSlot> {
        val raw = prefs.getString(KEY_SLOTS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<GeSlot>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val stName = o.optString("status", SlotStatus.BUYING.name)
                list.add(
                    GeSlot(
                        slotId = o.getString("slotId"),
                        itemId = o.getInt("itemId"),
                        itemName = o.optString("itemName", "Item"),
                        qty = o.optInt("qty", 1).coerceAtLeast(1),
                        buyPrice = o.optLong("buyPrice", 0L).coerceAtLeast(0L),
                        targetSellPrice = o.optLong("targetSellPrice", 0L).coerceAtLeast(0L),
                        status = SlotStatus.values().firstOrNull { it.name == stName } ?: SlotStatus.BUYING,
                        startedAtMillis = o.optLong("startedAtMillis", System.currentTimeMillis()),
                        taxExempt = o.optBoolean("taxExempt", false)
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveSlots(slots: List<GeSlot>) {
        val arr = JSONArray()
        for (s in slots) {
            arr.put(
                JSONObject()
                    .put("slotId", s.slotId)
                    .put("itemId", s.itemId)
                    .put("itemName", s.itemName)
                    .put("qty", s.qty)
                    .put("buyPrice", s.buyPrice)
                    .put("targetSellPrice", s.targetSellPrice)
                    .put("status", s.status.name)
                    .put("startedAtMillis", s.startedAtMillis)
                    .put("taxExempt", s.taxExempt)
            )
        }
        prefs.edit().putString(KEY_SLOTS, arr.toString()).apply()
    }

    fun loadLedger(): List<FlipRecord> {
        val raw = prefs.getString(KEY_LEDGER, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<FlipRecord>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    FlipRecord(
                        id = o.getString("id"),
                        itemId = o.optInt("itemId", 0),
                        itemName = o.optString("itemName", "Item"),
                        qty = o.optInt("qty", 1),
                        buyPrice = o.optLong("buyPrice", 0L),
                        sellPrice = o.optLong("sellPrice", 0L),
                        taxPaid = o.optLong("taxPaid", 0L),
                        netProfit = o.optLong("netProfit", 0L),
                        completedAtMillis = o.optLong("completedAtMillis", System.currentTimeMillis())
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveLedger(records: List<FlipRecord>) {
        val arr = JSONArray()
        val capped = records.take(250)
        for (r in capped) {
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("itemId", r.itemId)
                    .put("itemName", r.itemName)
                    .put("qty", r.qty)
                    .put("buyPrice", r.buyPrice)
                    .put("sellPrice", r.sellPrice)
                    .put("taxPaid", r.taxPaid)
                    .put("netProfit", r.netProfit)
                    .put("completedAtMillis", r.completedAtMillis)
            )
        }
        prefs.edit().putString(KEY_LEDGER, arr.toString()).apply()
    }

    fun loadMappingCache(): List<WikiMappingItem> {
        val raw = prefs.getString(KEY_MAPPING_CACHE, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<WikiMappingItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    WikiMappingItem(
                        id = o.getInt("id"),
                        name = o.getString("name"),
                        limit = o.optInt("limit", 1000).coerceAtLeast(1),
                        members = o.optBoolean("members", true)
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveMappingCache(mapping: List<WikiMappingItem>) {
        val arr = JSONArray()
        for (m in mapping) {
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("name", m.name)
                    .put("limit", m.limit)
                    .put("members", m.members)
            )
        }
        prefs.edit().putString(KEY_MAPPING_CACHE, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "ge_flipper_prefs_v1"
        private const val KEY_SETTINGS = "settings"
        private const val KEY_ITEMS = "items"
        private const val KEY_LAST_SYNC_MS = "last_sync_ms"
        private const val KEY_LATEST_REF_SEC = "latest_ref_sec"
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_LIMITS = "limits"
        private const val KEY_SLOTS = "slots"
        private const val KEY_LEDGER = "ledger"
        private const val KEY_MAPPING_CACHE = "mapping_cache"
        private const val KEY_SEED_VERSION = "seed_version"
    }
}
