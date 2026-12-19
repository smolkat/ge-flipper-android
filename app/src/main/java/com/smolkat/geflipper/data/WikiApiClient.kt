package com.smolkat.geflipper.data

import com.smolkat.geflipper.core.DefaultItems
import com.smolkat.geflipper.core.FlipItem
import com.smolkat.geflipper.core.WikiMappingItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class MarketSyncResult(
    val items: List<FlipItem>,
    val updatedCount: Int,
    val latestRefTimeSec: Long?
)

object WikiApiClient {
    private const val BASE_URL = "https://prices.runescape.wiki/api/v1/osrs"
    private const val USER_AGENT = "GEFlipper-Android/1.0 (OSRS GE flipping calculator)"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 12_000

    private fun getJson(endpoint: String): String {
        val conn = (URL("$BASE_URL/$endpoint").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code from $endpoint")
            }
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                val sb = StringBuilder(65536)
                val buf = CharArray(8192)
                while (true) {
                    val n = reader.read(buf)
                    if (n < 0) break
                    sb.append(buf, 0, n)
                }
                return sb.toString()
            }
        } finally {
            conn.disconnect()
        }
    }

    fun fetchMarketUpdate(currentItems: List<FlipItem>): MarketSyncResult {
        val latestRoot = JSONObject(getJson("latest"))
        val latestData = latestRoot.optJSONObject("data") ?: JSONObject()

        val h1Data = try {
            JSONObject(getJson("1h")).optJSONObject("data") ?: JSONObject()
        } catch (_: Exception) {
            JSONObject()
        }

        val h24Data = try {
            JSONObject(getJson("24h")).optJSONObject("data") ?: JSONObject()
        } catch (_: Exception) {
            JSONObject()
        }

        var maxTs = 0L
        var updatedCount = 0

        val updated = currentItems.map { item ->
            val key = item.id.toString()
            val live = latestData.optJSONObject(key)
            val v1h = h1Data.optJSONObject(key)
            val v24h = h24Data.optJSONObject(key)

            val liveHigh = live?.optLong("high", 0L) ?: 0L
            val liveLow = live?.optLong("low", 0L) ?: 0L
            val liveHighTime = if (live != null && live.has("highTime") && !live.isNull("highTime")) live.optLong("highTime") else null
            val liveLowTime = if (live != null && live.has("lowTime") && !live.isNull("lowTime")) live.optLong("lowTime") else null

            if (liveHigh > 0L && liveLow > 0L) {
                updatedCount++
                if (liveHighTime != null && liveHighTime > maxTs) maxTs = liveHighTime
                if (liveLowTime != null && liveLowTime > maxTs) maxTs = liveLowTime
            }

            item.copy(
                high = if (liveHigh > 0L) liveHigh else item.high,
                low = if (liveLow > 0L) liveLow else item.low,
                highTime = liveHighTime ?: item.highTime,
                lowTime = liveLowTime ?: item.lowTime,
                vol1hLow = v1h?.optLong("lowPriceVolume", item.vol1hLow) ?: item.vol1hLow,
                vol1hHigh = v1h?.optLong("highPriceVolume", item.vol1hHigh) ?: item.vol1hHigh,
                vol24hLow = v24h?.optLong("lowPriceVolume", item.vol24hLow) ?: item.vol24hLow,
                vol24hHigh = v24h?.optLong("highPriceVolume", item.vol24hHigh) ?: item.vol24hHigh,
                taxExempt = item.taxExempt || item.id in DefaultItems.TAX_EXEMPT_IDS
            )
        }

        return MarketSyncResult(
            items = updated,
            updatedCount = updatedCount,
            latestRefTimeSec = if (maxTs > 0L) maxTs else null
        )
    }

    fun fetchMapping(): List<WikiMappingItem> {
        val arr = JSONArray(getJson("mapping"))
        val list = ArrayList<WikiMappingItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val id = o.optInt("id", -1)
            val name = o.optString("name", "")
            val limit = o.optInt("limit", 0)
            if (id > 0 && name.isNotEmpty() && limit > 0) {
                list.add(
                    WikiMappingItem(
                        id = id,
                        name = name,
                        limit = limit,
                        members = o.optBoolean("members", true)
                    )
                )
            }
        }
        return list.sortedBy { it.name.lowercase() }
    }
}
