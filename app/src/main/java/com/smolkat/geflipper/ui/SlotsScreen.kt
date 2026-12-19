package com.smolkat.geflipper.ui

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.smolkat.geflipper.R
import com.smolkat.geflipper.core.GeMath
import com.smolkat.geflipper.core.GeSlot
import com.smolkat.geflipper.core.SlotMarketDelta
import com.smolkat.geflipper.core.SlotStatus
import com.smolkat.geflipper.data.FlipController
import com.smolkat.geflipper.ui.UiTheme.margins
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SlotsScreen(
    private val context: Context,
    private val controller: FlipController,
    private val onJumpToMarket: () -> Unit
) {
    val view: LinearLayout = UiTheme.col(context)

    private var palette: Palette = UiTheme.resolve(context, controller.settings.themeMode, controller.settings.accent)
    private var lastSig: String = ""
    private var limitTimers: MutableMap<Int, TextView> = HashMap()
    private val timeFmt = SimpleDateFormat("MMM d, HH:mm", Locale.US)

    fun render(p: Palette) {
        palette = p
        val sig = buildString {
            append(p.bg).append('|').append(p.accent).append('|')
            append(controller.settings.capitalGp).append('|')
            append(controller.settings.reserveGp).append('|')
            append(controller.settings.maxSlots).append('|')
            append(controller.slots.joinToString(",") { s ->
                val live = controller.getLiveItem(s.itemId)
                "${s.slotId}:${s.status.name}:${s.qty}:${s.buyPrice}:${s.targetSellPrice}:${live?.low ?: 0}:${live?.high ?: 0}"
            }).append('|')
            append(controller.limits.keys.sorted().joinToString(",")).append('|')
            append(controller.ledger.size).append(':').append(controller.ledger.firstOrNull()?.id ?: "")
        }

        if (sig == lastSig && view.childCount > 0) {
            updateCountdowns()
            return
        }
        lastSig = sig
        limitTimers.clear()
        buildContent(p)
    }

    fun updateCountdowns() {
        val now = System.currentTimeMillis()
        for ((itemId, tv) in limitTimers) {
            val entry = controller.limits[itemId]
            if (entry != null && entry.resetAtMillis > now) {
                tv.text = GeMath.formatCountdownMs(entry.resetAtMillis - now)
            } else {
                tv.text = "Ready!"
            }
        }
    }

    private fun buildContent(p: Palette) {
        view.removeAllViews()
        view.setBackgroundColor(p.bg)

        // Header
        val header = UiTheme.row(context).apply {
            setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 14f), UiTheme.dp(context, 16f), UiTheme.dp(context, 8f))
        }
        val titleCol = UiTheme.col(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(UiTheme.label(context, "GE Slots & Ledger", 20f, p.textPrimary, bold = true))
        titleCol.addView(
            UiTheme.label(
                context,
                "${controller.slots.size} / ${controller.settings.maxSlots} slots active • ${controller.limits.size} limit timers",
                11.5f,
                p.textMuted,
                tabular = true
            )
        )
        header.addView(titleCol)
        if (controller.slots.size < controller.settings.maxSlots) {
            header.addView(
                UiTheme.pillButton(
                    context, "+ Flip", p.onAccent, p.accent, p.ripple,
                    sizeSp = 11.5f, horizPadDp = 11f, vertPadDp = 6f
                ) { onJumpToMarket() }
            )
        }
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

        // Capital Allocation Card
        val locked = controller.lockedCapitalGp()
        val reserve = controller.settings.reserveGp.coerceAtMost(controller.settings.capitalGp)
        val freeTotal = controller.freeCapitalGp()
        val freeDeployable = (freeTotal - reserve).coerceAtLeast(0L)

        val allocCard = UiTheme.col(context).apply {
            background = UiTheme.roundedBg(context, p.surface, 16f, p.border, 1f)
            setPadding(UiTheme.dp(context, 14f), UiTheme.dp(context, 12f), UiTheme.dp(context, 14f), UiTheme.dp(context, 12f))
        }
        allocCard.addView(UiTheme.label(context, "CAPITAL ALLOCATION", 10f, p.textMuted, bold = true))
        val bar = CapitalAllocBar(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                UiTheme.dp(context, 11f)
            ).margins(context, top = 8f)
        }
        bar.setData(locked, freeDeployable, reserve, p.accent, p.positive, p.info, p.surfaceAlt)
        allocCard.addView(bar)

        val allocStats = UiTheme.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 10f)
        }
        allocStats.addView(miniStat(p, "In Offers", GeMath.formatCompact(locked), p.accent))
        allocStats.addView(miniStat(p, "Free Deploy.", GeMath.formatCompact(freeDeployable), p.positive))
        allocStats.addView(miniStat(p, "Reserve", GeMath.formatCompact(reserve), p.info))
        allocCard.addView(allocStats)
        body.addView(allocCard)

        // Active GE Slots Section
        body.addView(sectionHeader(p, "ACTIVE OFFERS (${controller.slots.size}/${controller.settings.maxSlots})"))

        if (controller.slots.isEmpty()) {
            val empty = UiTheme.col(context).apply {
                background = UiTheme.roundedBg(context, p.surface, 14f, p.border, 1f)
                setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 18f), UiTheme.dp(context, 16f), UiTheme.dp(context, 18f))
                gravity = Gravity.CENTER
            }
            empty.addView(UiTheme.label(context, "No active flips tracked yet", 13.5f, p.textSecondary, bold = true))
            empty.addView(
                UiTheme.label(
                    context,
                    "Open any item in Simulate and tap \"Start in GE Slot\" to track it here.",
                    11.5f,
                    p.textMuted
                ).apply {
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).margins(context, top = 4f)
                }
            )
            body.addView(empty)
        } else {
            for (slot in controller.slots) {
                body.addView(buildSlotCard(p, slot))
            }
        }

        // Active 4h Buy Limit Timers
        body.addView(sectionHeader(p, "4-HOUR BUY LIMIT TIMERS (${controller.limits.size})"))
        if (controller.limits.isEmpty()) {
            body.addView(
                UiTheme.label(context, "No buy limits active. All items are ready to flip.", 12f, p.textMuted).apply {
                    background = UiTheme.roundedBg(context, p.surface, 12f, p.border, 1f)
                    setPadding(UiTheme.dp(context, 13f), UiTheme.dp(context, 12f), UiTheme.dp(context, 13f), UiTheme.dp(context, 12f))
                }
            )
        } else {
            val limCard = UiTheme.col(context).apply {
                background = UiTheme.roundedBg(context, p.surface, 14f, p.border, 1f)
                setPadding(UiTheme.dp(context, 12f), UiTheme.dp(context, 6f), UiTheme.dp(context, 12f), UiTheme.dp(context, 6f))
            }
            val now = System.currentTimeMillis()
            val sortedLimits = controller.limits.values.sortedBy { it.resetAtMillis }
            sortedLimits.forEachIndexed { idx, entry ->
                val row = UiTheme.row(context).apply {
                    setPadding(0, UiTheme.dp(context, 8f), 0, UiTheme.dp(context, 8f))
                }
                row.addView(
                    UiTheme.label(context, entry.itemName, 13f, p.textPrimary, bold = true).apply {
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                )
                val cdTv = UiTheme.badge(
                    context,
                    GeMath.formatCountdownMs(entry.resetAtMillis - now),
                    p.warning,
                    p.warningSoft,
                    sizeSp = 11f
                )
                limitTimers[entry.itemId] = cdTv
                row.addView(cdTv)
                row.addView(
                    UiTheme.pillButton(
                        context, "Clear", p.textMuted, p.surfaceAlt, p.ripple,
                        sizeSp = 10.5f, horizPadDp = 8f, vertPadDp = 4f
                    ) { controller.clearLimit(entry.itemId) }.apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).margins(context, left = 6f)
                    }
                )
                limCard.addView(row)
                if (idx < sortedLimits.lastIndex) limCard.addView(UiTheme.divider(context, p.border))
            }
            body.addView(limCard)
        }

        // Profit Ledger & Chart
        val totalProfit = controller.ledger.sumOf { it.netProfit }
        val dayCutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        val todayProfit = controller.ledger.filter { it.completedAtMillis >= dayCutoff }.sumOf { it.netProfit }
        val wins = controller.ledger.count { it.netProfit > 0L }
        val winRate = if (controller.ledger.isNotEmpty()) (wins * 100) / controller.ledger.size else 0

        body.addView(sectionHeader(p, "PROFIT LEDGER (${controller.ledger.size})"))
        val summaryCard = UiTheme.col(context).apply {
            background = UiTheme.roundedBg(context, p.surface, 14f, p.border, 1f)
            setPadding(UiTheme.dp(context, 13f), UiTheme.dp(context, 12f), UiTheme.dp(context, 13f), UiTheme.dp(context, 12f))
        }
        val sumRow = UiTheme.row(context)
        sumRow.addView(miniStat(p, "Total Profit", GeMath.formatSignedGp(totalProfit), if (totalProfit >= 0L) p.positive else p.negative))
        sumRow.addView(miniStat(p, "Last 24h", GeMath.formatSignedGp(todayProfit), if (todayProfit >= 0L) p.positive else p.negative))
        sumRow.addView(miniStat(p, "Win Rate", if (controller.ledger.isEmpty()) "—" else "$winRate%", p.info))
        summaryCard.addView(sumRow)

        if (controller.ledger.isNotEmpty()) {
            val chart = ProfitBarChart(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    UiTheme.dp(context, 78f)
                ).margins(context, top = 12f)
            }
            // Oldest -> newest for left-to-right reading
            val recentProfits = controller.ledger.take(14).reversed().map { it.netProfit }
            chart.setData(recentProfits, p.positive, p.negative, p.border)
            summaryCard.addView(chart)
            summaryCard.addView(
                UiTheme.label(context, "Last ${recentProfits.size} completed flips", 10f, p.textMuted).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).margins(context, top = 4f)
                }
            )
        }
        body.addView(summaryCard)

        // Ledger entries
        if (controller.ledger.isNotEmpty()) {
            val ledgerCard = UiTheme.col(context).apply {
                background = UiTheme.roundedBg(context, p.surface, 14f, p.border, 1f)
                setPadding(UiTheme.dp(context, 12f), UiTheme.dp(context, 6f), UiTheme.dp(context, 12f), UiTheme.dp(context, 6f))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 10f)
            }
            val recent = controller.ledger.take(25)
            recent.forEachIndexed { idx, rec ->
                val row = UiTheme.row(context).apply {
                    setPadding(0, UiTheme.dp(context, 8f), 0, UiTheme.dp(context, 8f))
                    setOnLongClickListener {
                        AlertDialog.Builder(context)
                            .setTitle("Delete Flip Record?")
                            .setMessage("Remove ${rec.itemName} (${GeMath.formatSignedGp(rec.netProfit)} GP)?")
                            .setPositiveButton("Delete") { _, _ -> controller.deleteLedgerRecord(rec.id) }
                            .setNegativeButton("Cancel", null)
                            .show()
                        true
                    }
                }
                val lCol = UiTheme.col(context).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                lCol.addView(UiTheme.label(context, "${rec.itemName} ×${GeMath.formatGp(rec.qty.toLong())}", 12.5f, p.textPrimary, bold = true))
                lCol.addView(
                    UiTheme.label(
                        context,
                        "${GeMath.formatGp(rec.buyPrice)} → ${GeMath.formatGp(rec.sellPrice)} • Tax ${GeMath.formatCompact(rec.taxPaid)} • ${timeFmt.format(Date(rec.completedAtMillis))}",
                        10f,
                        p.textMuted,
                        tabular = true
                    )
                )
                row.addView(lCol)
                val rCol = UiTheme.col(context).apply { gravity = Gravity.END }
                rCol.addView(
                    UiTheme.label(
                        context,
                        GeMath.formatSignedGp(rec.netProfit),
                        12.5f,
                        if (rec.netProfit >= 0L) p.positive else p.negative,
                        bold = true,
                        tabular = true
                    )
                )
                rCol.addView(
                    UiTheme.label(
                        context,
                        String.format(Locale.US, "%.2f%%", rec.roiPct),
                        10f,
                        p.textMuted,
                        tabular = true
                    )
                )
                row.addView(rCol)
                ledgerCard.addView(row)
                if (idx < recent.lastIndex) ledgerCard.addView(UiTheme.divider(context, p.border))
            }
            body.addView(ledgerCard)

            body.addView(
                UiTheme.label(context, "Tip: Long-press any history row to delete it.", 10.5f, p.textMuted).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).margins(context, top = 6f)
                }
            )
        }

        scroll.addView(body)
        view.addView(scroll)
    }

    private fun buildSlotCard(p: Palette, slot: GeSlot): View {
        val statusColor = when (slot.status) {
            SlotStatus.BUYING -> p.info
            SlotStatus.SELLING -> p.accent
            SlotStatus.READY -> p.positive
        }
        val statusBg = when (slot.status) {
            SlotStatus.BUYING -> p.infoSoft
            SlotStatus.SELLING -> p.accentSoft
            SlotStatus.READY -> p.positiveSoft
        }

        val card = UiTheme.col(context).apply {
            background = UiTheme.roundedBg(context, p.surface, 14f, UiTheme.withAlpha(p.warning, 0x88), 1.25f)
            setPadding(UiTheme.dp(context, 13f), UiTheme.dp(context, 11f), UiTheme.dp(context, 13f), UiTheme.dp(context, 11f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, bottom = 9f)
        }

        val top = UiTheme.row(context)
        top.addView(
            ImageView(context).apply {
                layoutParams = LinearLayout.LayoutParams(UiTheme.dp(context, 14f), UiTheme.dp(context, 14f))
                    .margins(context, right = 5f)
                setImageResource(R.drawable.ic_lock)
                imageTintList = ColorStateList.valueOf(p.warning)
            }
        )
        top.addView(
            UiTheme.label(context, slot.itemName, 14f, p.textPrimary, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        top.addView(UiTheme.badge(context, "LOCKED • ${slot.status.label.uppercase(Locale.US)}", statusColor, statusBg, sizeSp = 9.5f))
        card.addView(top)

        // Locked prices grid (unaffected by live sync)
        val mid = UiTheme.row(context).apply {
            background = UiTheme.roundedBg(context, p.surfaceAlt, 9f)
            setPadding(UiTheme.dp(context, 10f), UiTheme.dp(context, 7f), UiTheme.dp(context, 10f), UiTheme.dp(context, 7f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 7f)
        }
        val bCol = UiTheme.col(context).apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        bCol.addView(UiTheme.label(context, "LOCKED BUY", 8.5f, p.textMuted, bold = true))
        bCol.addView(UiTheme.label(context, GeMath.formatGp(slot.buyPrice), 12.5f, p.info, bold = true, tabular = true))
        val sCol = UiTheme.col(context).apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        sCol.addView(UiTheme.label(context, "TARGET SELL", 8.5f, p.textMuted, bold = true))
        sCol.addView(UiTheme.label(context, GeMath.formatGp(slot.targetSellPrice), 12.5f, p.accent, bold = true, tabular = true))
        val pCol = UiTheme.col(context).apply {
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.1f)
        }
        pCol.addView(UiTheme.label(context, "EST. PROFIT (×${GeMath.formatCompact(slot.qty.toLong())})", 8.5f, p.textMuted, bold = true))
        pCol.addView(
            UiTheme.label(
                context,
                GeMath.formatSignedGp(slot.expectedProfit),
                12.5f,
                if (slot.expectedProfit >= 0L) p.positive else p.negative,
                bold = true,
                tabular = true
            )
        )
        mid.addView(bCol)
        mid.addView(sCol)
        mid.addView(pCol)
        card.addView(mid)

        // Break-even + live market comparison strip
        val liveItem = controller.getLiveItem(slot.itemId)
        val liveLine = buildString {
            append("Break-even: ${GeMath.formatGp(slot.breakEvenSell)}")
            if (slot.isBelowBreakEven) append(" ⚠")
            if (liveItem != null && liveItem.low > 0L && liveItem.high > 0L) {
                val delta = SlotMarketDelta.compute(slot, liveItem)
                val sSign = if (delta.sellDeltaFromLive > 0L) "+" else ""
                append("  •  Live: ${GeMath.formatGp(delta.liveLow)}/${GeMath.formatGp(delta.liveHigh)}")
                if (delta.sellDeltaFromLive != 0L) {
                    append(" ($sSign${GeMath.formatCompact(delta.sellDeltaFromLive)} vs target)")
                }
            }
        }
        card.addView(
            UiTheme.label(
                context,
                liveLine,
                10f,
                if (slot.isBelowBreakEven) p.negative else p.textMuted,
                tabular = true
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 5f)
            }
        )

        val acts = UiTheme.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 9f)
        }
        acts.addView(
            UiTheme.pillButton(
                context, "Cancel", p.textMuted, p.surfaceAlt, p.ripple,
                sizeSp = 10.5f, horizPadDp = 8f, vertPadDp = 5f
            ) { controller.removeSlot(slot.slotId) }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, right = 5f)
            }
        )
        acts.addView(
            UiTheme.pillButton(
                context, "Edit Lock", p.warning, p.warningSoft, p.ripple,
                sizeSp = 10.5f, horizPadDp = 8f, vertPadDp = 5f
            ) { showEditLockDialog(slot) }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, right = 5f)
            }
        )
        acts.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        if (slot.status != SlotStatus.READY) {
            val nextLabel = if (slot.status == SlotStatus.BUYING) "Selling" else "Ready"
            acts.addView(
                UiTheme.pillButton(
                    context, nextLabel, p.info, p.infoSoft, p.ripple,
                    sizeSp = 10.5f, horizPadDp = 9f, vertPadDp = 5f
                ) { controller.advanceSlotStatus(slot.slotId) }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).margins(context, right = 5f)
                }
            )
        }
        acts.addView(
            UiTheme.pillButton(
                context, "Log Profit", p.onAccent, p.positive, p.ripple,
                sizeSp = 10.5f, horizPadDp = 10f, vertPadDp = 5f
            ) { showCompleteDialog(slot) }
        )
        card.addView(acts)
        return card
    }

    private fun showEditLockDialog(slot: GeSlot) {
        val box = UiTheme.col(context).apply {
            setPadding(UiTheme.dp(context, 18f), UiTheme.dp(context, 12f), UiTheme.dp(context, 18f), UiTheme.dp(context, 4f))
        }
        box.addView(UiTheme.label(context, "Locked Buy Price (GP)", 11.5f, palette.textSecondary, bold = true))
        val buyEt = EditText(context).apply {
            setText(slot.buyPrice.toString())
            isSingleLine = true
        }
        box.addView(buyEt)

        box.addView(
            UiTheme.label(context, "Locked Target Sell Price (GP)", 11.5f, palette.textSecondary, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 10f)
            }
        )
        val sellEt = EditText(context).apply {
            setText(slot.targetSellPrice.toString())
            isSingleLine = true
        }
        box.addView(sellEt)

        box.addView(
            UiTheme.label(context, "Quantity", 11.5f, palette.textSecondary, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 10f)
            }
        )
        val qtyEt = EditText(context).apply {
            setText(slot.qty.toString())
            isSingleLine = true
        }
        box.addView(qtyEt)

        AlertDialog.Builder(context)
            .setTitle("Edit Lock: ${slot.itemName}")
            .setView(box)
            .setPositiveButton("Save Lock") { _, _ ->
                val b = GeMath.parseGpInput(buyEt.text?.toString() ?: "") ?: slot.buyPrice
                val s = GeMath.parseGpInput(sellEt.text?.toString() ?: "") ?: slot.targetSellPrice
                val q = (GeMath.parseGpInput(qtyEt.text?.toString() ?: "") ?: slot.qty.toLong()).toInt().coerceAtLeast(1)
                controller.updateSlotPrices(slot.slotId, b, s, q)
                Toast.makeText(context, "Updated locked prices", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showCompleteDialog(slot: GeSlot) {
        val box = UiTheme.col(context).apply {
            setPadding(UiTheme.dp(context, 18f), UiTheme.dp(context, 12f), UiTheme.dp(context, 18f), UiTheme.dp(context, 4f))
        }
        box.addView(
            UiTheme.label(
                context,
                "Locked Buy: ${GeMath.formatGp(slot.buyPrice)} GP • Break-Even: ${GeMath.formatGp(slot.breakEvenSell)} GP",
                11.5f,
                palette.textMuted,
                tabular = true
            )
        )
        box.addView(
            UiTheme.label(context, "Actual Sell Price (GP)", 11.5f, palette.textSecondary, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 10f)
            }
        )
        val sellEt = EditText(context).apply {
            setText(slot.targetSellPrice.toString())
            isSingleLine = true
        }
        box.addView(sellEt)

        box.addView(
            UiTheme.label(context, "Quantity Sold", 11.5f, palette.textSecondary, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 10f)
            }
        )
        val qtyEt = EditText(context).apply {
            setText(slot.qty.toString())
            isSingleLine = true
        }
        box.addView(qtyEt)

        val previewTv = UiTheme.label(context, "", 12f, palette.positive, bold = true, tabular = true).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 10f)
        }
        fun refreshPreview() {
            val sp = GeMath.parseGpInput(sellEt.text?.toString() ?: "") ?: slot.targetSellPrice
            val q = (GeMath.parseGpInput(qtyEt.text?.toString() ?: "") ?: slot.qty.toLong()).coerceAtLeast(1L)
            val tax = GeMath.calcGeTax(sp, slot.taxExempt)
            val prof = (sp - tax - slot.buyPrice) * q
            previewTv.text = "Net Profit: ${GeMath.formatSignedGp(prof)} GP (tax -${GeMath.formatGp(tax * q)})"
            previewTv.setTextColor(if (prof >= 0L) palette.positive else palette.negative)
        }
        val pw = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { refreshPreview() }
        }
        sellEt.addTextChangedListener(pw)
        qtyEt.addTextChangedListener(pw)
        refreshPreview()
        box.addView(previewTv)

        AlertDialog.Builder(context)
            .setTitle("Complete ${slot.itemName}")
            .setView(box)
            .setPositiveButton("Log Flip") { _, _ ->
                val sellP = GeMath.parseGpInput(sellEt.text?.toString() ?: "") ?: slot.targetSellPrice
                val qty = (GeMath.parseGpInput(qtyEt.text?.toString() ?: "") ?: slot.qty.toLong()).toInt().coerceAtLeast(1)
                controller.completeSlot(slot.slotId, sellP, qty)
                Toast.makeText(context, "Flip logged to profit ledger!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun sectionHeader(p: Palette, title: String): TextView {
        return UiTheme.label(context, title, 10.5f, p.textMuted, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 16f, bottom = 7f, left = 2f)
        }
    }

    private fun miniStat(p: Palette, label: String, value: String, color: Int): LinearLayout {
        return UiTheme.col(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(UiTheme.label(context, label, 10f, p.textMuted))
            addView(UiTheme.label(context, value, 13.5f, color, bold = true, tabular = true))
        }
    }
}
