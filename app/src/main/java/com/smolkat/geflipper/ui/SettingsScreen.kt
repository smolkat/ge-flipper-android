package com.smolkat.geflipper.ui

import android.app.AlertDialog
import android.content.Context
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.smolkat.geflipper.core.AccentPalette
import com.smolkat.geflipper.core.GeMath
import com.smolkat.geflipper.core.ThemeMode
import com.smolkat.geflipper.data.FlipController
import com.smolkat.geflipper.ui.UiTheme.margins

class SettingsScreen(
    private val context: Context,
    private val controller: FlipController,
    private val onRequestNotifications: () -> Unit,
    private val onOpenAddItem: () -> Unit
) {
    val view: LinearLayout = UiTheme.col(context)
    private var lastSig: String = ""

    fun render(p: Palette) {
        val s = controller.settings
        val sig = "${p.bg}|${p.accent}|${s.capitalGp}|${s.reserveGp}|${s.maxSlots}|${s.autoSyncMinutes}|${s.limitNotifications}|${s.themeMode.name}|${s.accent.name}|${controller.items.size}|${controller.ledger.size}"
        if (sig == lastSig && view.childCount > 0) return
        lastSig = sig
        buildContent(p)
    }

    private fun buildContent(p: Palette) {
        view.removeAllViews()
        view.setBackgroundColor(p.bg)

        val header = UiTheme.col(context).apply {
            setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 14f), UiTheme.dp(context, 16f), UiTheme.dp(context, 8f))
        }
        header.addView(UiTheme.label(context, "Settings", 20f, p.textPrimary, bold = true))
        header.addView(UiTheme.label(context, "Bankroll, theme, sync & flipping guide", 11.5f, p.textMuted))
        view.addView(header)

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            isVerticalScrollBarEnabled = false
        }
        val body = UiTheme.col(context).apply {
            setPadding(UiTheme.dp(context, 14f), UiTheme.dp(context, 4f), UiTheme.dp(context, 14f), UiTheme.dp(context, 24f))
        }

        // Bankroll Card
        val bankCard = card(p)
        bankCard.addView(UiTheme.label(context, "BANKROLL & SLOTS", 10f, p.textMuted, bold = true))

        val capRow = settingRow(p, "Capital Stack", "${GeMath.formatGp(controller.settings.capitalGp)} GP", "Edit") {
            promptGp("Capital Stack (e.g. 11m, 50m)", controller.settings.capitalGp) { value ->
                controller.updateSettings { it.copy(capitalGp = value.coerceAtLeast(100_000L)) }
            }
        }
        bankCard.addView(capRow)

        // Stack presets
        val presetRow = UiTheme.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 6f, bottom = 10f)
        }
        val stackPresets = listOf(
            "3M" to 3_000_000L,
            "11M" to 11_000_000L,
            "25M" to 25_000_000L,
            "100M" to 100_000_000L
        )
        stackPresets.forEachIndexed { idx, (lbl, amt) ->
            val active = controller.settings.capitalGp == amt
            presetRow.addView(
                UiTheme.pillButton(
                    context, lbl,
                    if (active) p.onAccent else p.textSecondary,
                    if (active) p.accent else p.surfaceAlt,
                    p.ripple,
                    if (active) null else p.border,
                    sizeSp = 11.5f, horizPadDp = 6f, vertPadDp = 6f
                ) {
                    controller.updateSettings { it.copy(capitalGp = amt) }
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        .margins(context, right = if (idx < stackPresets.lastIndex) 6f else 0f)
                }
            )
        }
        bankCard.addView(presetRow)
        bankCard.addView(UiTheme.divider(context, p.border))

        bankCard.addView(
            settingRow(p, "Liquid Reserve", "${GeMath.formatGp(controller.settings.reserveGp)} GP", "Edit") {
                promptGp("Reserve GP (e.g. 2m for herb runs)", controller.settings.reserveGp) { value ->
                    controller.updateSettings { it.copy(reserveGp = value.coerceAtLeast(0L)) }
                }
            }
        )
        bankCard.addView(UiTheme.divider(context, p.border))

        // GE Slots selector
        bankCard.addView(
            UiTheme.label(context, "Active GE Slots (${controller.settings.maxSlots})", 12f, p.textPrimary, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 10f, bottom = 6f)
            }
        )
        val slotRow = UiTheme.row(context)
        listOf(3, 4, 6, 8).forEachIndexed { idx, count ->
            val active = controller.settings.maxSlots == count
            slotRow.addView(
                UiTheme.pillButton(
                    context, if (count == 3) "3 (F2P)" else "$count Slots",
                    if (active) p.onAccent else p.textSecondary,
                    if (active) p.accent else p.surfaceAlt,
                    p.ripple,
                    if (active) null else p.border,
                    sizeSp = 11f, horizPadDp = 4f, vertPadDp = 6f
                ) {
                    controller.updateSettings { it.copy(maxSlots = count) }
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        .margins(context, right = if (idx < 3) 6f else 0f)
                }
            )
        }
        bankCard.addView(slotRow)
        body.addView(bankCard)

        // Appearance Card
        val themeCard = card(p).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 12f)
        }
        themeCard.addView(UiTheme.label(context, "APPEARANCE", 10f, p.textMuted, bold = true))

        val modeRow = UiTheme.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 8f)
        }
        ThemeMode.values().forEachIndexed { idx, mode ->
            val active = controller.settings.themeMode == mode
            modeRow.addView(
                UiTheme.pillButton(
                    context, mode.label,
                    if (active) p.onAccent else p.textSecondary,
                    if (active) p.accent else p.surfaceAlt,
                    p.ripple,
                    if (active) null else p.border,
                    sizeSp = 12f, horizPadDp = 4f, vertPadDp = 7f
                ) {
                    controller.updateSettings { it.copy(themeMode = mode) }
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        .margins(context, right = if (idx < 3) 5f else 0f)
                }
            )
        }
        themeCard.addView(modeRow)

        val accentRow = UiTheme.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 8f)
        }
        AccentPalette.values().forEachIndexed { idx, acc ->
            val active = controller.settings.accent == acc
            accentRow.addView(
                UiTheme.pillButton(
                    context, acc.label,
                    if (active) acc.onAccentHex else acc.hex,
                    if (active) acc.hex else UiTheme.withAlpha(acc.hex, 0x22),
                    p.ripple,
                    if (active) null else UiTheme.withAlpha(acc.hex, 0x66),
                    sizeSp = 11.5f, horizPadDp = 4f, vertPadDp = 6f
                ) {
                    controller.updateSettings { it.copy(accent = acc) }
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        .margins(context, right = if (idx < 3) 5f else 0f)
                }
            )
        }
        themeCard.addView(accentRow)
        body.addView(themeCard)

        // Sync & Data Card
        val syncCard = card(p).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 12f)
        }
        syncCard.addView(UiTheme.label(context, "SYNC, ALERTS & ITEMS", 10f, p.textMuted, bold = true))

        syncCard.addView(
            UiTheme.label(context, "Auto-Sync Interval", 12f, p.textPrimary, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 10f, bottom = 6f)
            }
        )
        val syncRow = UiTheme.row(context)
        listOf(0 to "Manual", 1 to "1m", 5 to "5m", 15 to "15m").forEachIndexed { idx, (mins, lbl) ->
            val active = controller.settings.autoSyncMinutes == mins
            syncRow.addView(
                UiTheme.pillButton(
                    context, lbl,
                    if (active) p.onAccent else p.textSecondary,
                    if (active) p.accent else p.surfaceAlt,
                    p.ripple,
                    if (active) null else p.border,
                    sizeSp = 11.5f, horizPadDp = 4f, vertPadDp = 6f
                ) {
                    controller.updateSettings { it.copy(autoSyncMinutes = mins) }
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        .margins(context, right = if (idx < 3) 6f else 0f)
                }
            )
        }
        syncCard.addView(syncRow)

        syncCard.addView(
            UiTheme.divider(context, p.border).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    UiTheme.dp(context, 1f).coerceAtLeast(1)
                ).margins(context, top = 10f)
            }
        )

        syncCard.addView(
            settingRow(
                p,
                "4h Limit Notifications",
                if (controller.settings.limitNotifications) "Enabled" else "Off",
                if (controller.settings.limitNotifications) "Turn Off" else "Enable"
            ) {
                val next = !controller.settings.limitNotifications
                controller.updateSettings { it.copy(limitNotifications = next) }
                if (next) onRequestNotifications()
            }
        )
        syncCard.addView(UiTheme.divider(context, p.border))

        syncCard.addView(
            settingRow(p, "Tracked Items", "${controller.items.size} items", "+ Add Item") {
                onOpenAddItem()
            }
        )
        syncCard.addView(UiTheme.divider(context, p.border))

        syncCard.addView(
            settingRow(p, "Profit Ledger", "${controller.ledger.size} flips logged", "Clear") {
                if (controller.ledger.isEmpty()) {
                    Toast.makeText(context, "Ledger is already empty.", Toast.LENGTH_SHORT).show()
                } else {
                    AlertDialog.Builder(context)
                        .setTitle("Clear Profit Ledger?")
                        .setMessage("This permanently removes all ${controller.ledger.size} logged flips.")
                        .setPositiveButton("Clear") { _, _ -> controller.clearLedger() }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            }
        )
        body.addView(syncCard)

        // Strategy Guide Card (ported & expanded from original HTML footer)
        val guideCard = card(p).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 12f)
        }
        guideCard.addView(UiTheme.label(context, "OSRS FLIPPING GUIDE", 10f, p.textMuted, bold = true))
        guideCard.addView(guideTip(p, "2% GE Tax Rule", "Seller pays floored 2% of sell price. Items under 50 GP (and bonds) are 0% tax. Max tax is capped at 5,000,000 GP (250M+ sell)."))
        guideCard.addView(guideTip(p, "Overnight Routine", "Before bed, put buy offers on 6–8 high-volume items (Runes, Cannonballs, Sharks) 1–2 GP under low, then sell near high in the morning."))
        guideCard.addView(guideTip(p, "Risk Management", "Keep liquid reserve GP for herb runs or dips. Spread capital across 4–6 consumables instead of going all-in on one volatile item."))
        guideCard.addView(guideTip(p, "Data Source", "Live prices & 1h/24h volume flows come from prices.runescape.wiki. Zero ads, zero tracking, pure local storage."))
        body.addView(guideCard)

        scroll.addView(body)
        view.addView(scroll)
    }

    private fun card(p: Palette): LinearLayout {
        return UiTheme.col(context).apply {
            background = UiTheme.roundedBg(context, p.surface, 14f, p.border, 1f)
            setPadding(UiTheme.dp(context, 13f), UiTheme.dp(context, 12f), UiTheme.dp(context, 13f), UiTheme.dp(context, 12f))
        }
    }

    private fun settingRow(
        p: Palette,
        title: String,
        subtitle: String,
        actionLabel: String,
        onClick: () -> Unit
    ): LinearLayout {
        return UiTheme.row(context).apply {
            setPadding(0, UiTheme.dp(context, 9f), 0, UiTheme.dp(context, 9f))
            val lCol = UiTheme.col(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            lCol.addView(UiTheme.label(context, title, 13f, p.textPrimary, bold = true))
            lCol.addView(UiTheme.label(context, subtitle, 11.5f, p.textMuted, tabular = true))
            addView(lCol)
            addView(
                UiTheme.pillButton(
                    context, actionLabel, p.accent, p.accentSoft, p.ripple,
                    UiTheme.withAlpha(p.accent, 0x66),
                    sizeSp = 11f, horizPadDp = 10f, vertPadDp = 5f,
                    onClick = onClick
                )
            )
        }
    }

    private fun guideTip(p: Palette, title: String, desc: String): LinearLayout {
        return UiTheme.col(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 9f)
            addView(UiTheme.label(context, title, 12.5f, p.accent, bold = true))
            addView(UiTheme.label(context, desc, 11.5f, p.textSecondary))
        }
    }

    private fun promptGp(title: String, current: Long, onSave: (Long) -> Unit) {
        val et = EditText(context).apply {
            setText(current.toString())
            isSingleLine = true
            hint = "e.g. 11m, 2.5m, 500k"
        }
        val wrap = UiTheme.col(context).apply {
            setPadding(UiTheme.dp(context, 18f), UiTheme.dp(context, 10f), UiTheme.dp(context, 18f), UiTheme.dp(context, 2f))
            addView(et)
        }
        AlertDialog.Builder(context)
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton("Save") { _, _ ->
                val parsed = GeMath.parseGpInput(et.text?.toString() ?: "")
                if (parsed != null) {
                    onSave(parsed)
                } else {
                    Toast.makeText(context, "Invalid GP amount. Try 11m or 500k.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
