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
import com.smolkat.geflipper.core.AnalyzedItem
import com.smolkat.geflipper.core.GeMath
import com.smolkat.geflipper.core.GeSlot
import com.smolkat.geflipper.core.ItemHistory
import com.smolkat.geflipper.core.MarketRegime
import com.smolkat.geflipper.core.SlotMarketDelta
import com.smolkat.geflipper.core.TradeVerdict
import com.smolkat.geflipper.data.FlipController
import com.smolkat.geflipper.ui.UiTheme.margins
import java.util.Locale
import kotlin.math.min

class SimulatorScreen(
    private val context: Context,
    private val controller: FlipController,
    private val onSentToSlot: () -> Unit
) {
    val view: LinearLayout = UiTheme.col(context)

    private var palette: Palette = UiTheme.resolve(context, controller.settings.themeMode, controller.settings.accent)
    private var loadedItemId: Int = -1
    private var editingLockedSlotId: String? = null
    private var lastShellSig: String = ""
    private var suppressWatchers = false

    private var buyInput: EditText? = null
    private var sellInput: EditText? = null
    private var qtyInput: EditText? = null

    private var profitValueTv: TextView? = null
    private var roiBadgeTv: TextView? = null
    private var investTv: TextView? = null
    private var affordBadgeTv: TextView? = null
    private var taxTv: TextView? = null
    private var taxUnitTv: TextView? = null
    private var proceedsTv: TextView? = null
    private var breakEvenTv: TextView? = null
    private var unitProfitTv: TextView? = null
    private var gpHourTv: TextView? = null
    private var estBuyTv: TextView? = null
    private var estSellTv: TextView? = null
    private var volStatsTv: TextView? = null
    private var breakdownBar: CostBreakdownBar? = null
    private var volumeBar: VolumeFlowBar? = null
    private var scenariosCol: LinearLayout? = null
    private var limitInfoTv: TextView? = null
    private var headerSubTv: TextView? = null
    private var liveDeltaTv: TextView? = null
    private var taContainer: LinearLayout? = null
    private var selectedChartDays: Int = 30
    private var lastTaSig: String = ""

    fun render(p: Palette) {
        palette = p
        val analyzed = controller.getSelectedAnalyzed() ?: return
        // Automatically fetch 7d/30d/90d history on demand when viewing an item
        controller.ensureHistoryForItem(analyzed.item.id)
        val activeSlot = controller.getActiveSlotForItem(analyzed.item.id)
        val isLocked = activeSlot != null && editingLockedSlotId != activeSlot.slotId
        val slotSig = if (activeSlot != null) {
            "${activeSlot.slotId}:${activeSlot.status.name}:${activeSlot.buyPrice}:${activeSlot.targetSellPrice}:${activeSlot.qty}:$isLocked"
        } else {
            "NONE"
        }
        // Intentionally excludes live low/high prices so background sync never wipes user inputs
        val shellSig = "${p.bg}|${p.accent}|${analyzed.item.id}|$slotSig"

        if (lastShellSig != shellSig || view.childCount == 0) {
            val isNewItem = loadedItemId != analyzed.item.id
            val wasEditingSame = activeSlot != null && editingLockedSlotId == activeSlot.slotId
            val savedBuy = if (!isNewItem && (activeSlot == null || wasEditingSame)) buyInput?.text?.toString() else null
            val savedSell = if (!isNewItem && (activeSlot == null || wasEditingSame)) sellInput?.text?.toString() else null
            val savedQty = if (!isNewItem && (activeSlot == null || wasEditingSame)) qtyInput?.text?.toString() else null

            lastShellSig = shellSig
            loadedItemId = analyzed.item.id
            if (activeSlot == null) editingLockedSlotId = null

            buildLayout(p, analyzed, activeSlot, isLocked)

            if (activeSlot != null && isLocked) {
                suppressWatchers = true
                buyInput?.setText(activeSlot.buyPrice.toString())
                sellInput?.setText(activeSlot.targetSellPrice.toString())
                qtyInput?.setText(activeSlot.qty.toString())
                suppressWatchers = false
            } else if (savedBuy != null && savedSell != null && savedQty != null) {
                suppressWatchers = true
                buyInput?.setText(savedBuy)
                sellInput?.setText(savedSell)
                qtyInput?.setText(savedQty)
                suppressWatchers = false
            } else if (activeSlot != null) {
                suppressWatchers = true
                buyInput?.setText(activeSlot.buyPrice.toString())
                sellInput?.setText(activeSlot.targetSellPrice.toString())
                qtyInput?.setText(activeSlot.qty.toString())
                suppressWatchers = false
            } else {
                applyDefaultValues(analyzed)
            }
        } else {
            // Live sync updated prices/volumes without rebuilding or touching locked inputs
            headerSubTv?.text = "${analyzed.item.category.label} • Live Low ${GeMath.formatGp(analyzed.item.low)} / High ${GeMath.formatGp(analyzed.item.high)}"
            updateLiveDeltaText(activeSlot, analyzed)
        }
        renderTaCard(p, analyzed, controller.getHistoryForItem(analyzed.item.id), isLocked)
        recalculate(analyzed, activeSlot, isLocked)
    }

    fun loadItemFresh(itemId: Int) {
        loadedItemId = -1
        editingLockedSlotId = null
        lastShellSig = ""
        lastTaSig = ""
        controller.selectItem(itemId)
    }

    private fun applyDefaultValues(a: AnalyzedItem) {
        suppressWatchers = true
        buyInput?.setText(a.item.low.toString())
        sellInput?.setText(a.item.high.toString())
        val maxAfford = if (a.item.low > 0L) (controller.settings.capitalGp / a.item.low).toInt() else a.item.limit
        val defaultQty = min(a.item.limit, maxAfford.coerceAtLeast(1)).coerceAtLeast(1)
        qtyInput?.setText(defaultQty.toString())
        suppressWatchers = false
    }

    private fun buildLayout(p: Palette, a: AnalyzedItem, activeSlot: GeSlot?, isLocked: Boolean) {
        view.removeAllViews()
        view.setBackgroundColor(p.bg)

        // Header
        val header = UiTheme.row(context).apply {
            setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 14f), UiTheme.dp(context, 16f), UiTheme.dp(context, 8f))
        }
        val titleCol = UiTheme.col(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(UiTheme.label(context, a.item.name, 19f, p.textPrimary, bold = true))
        val sTv = UiTheme.label(
            context,
            "${a.item.category.label} • Live Low ${GeMath.formatGp(a.item.low)} / High ${GeMath.formatGp(a.item.high)}",
            11.5f,
            p.textMuted,
            tabular = true
        )
        headerSubTv = sTv
        titleCol.addView(sTv)
        header.addView(titleCol)

        header.addView(
            UiTheme.badge(
                context,
                if (activeSlot != null) "LOCKED" else "Score ${a.flipScore}",
                if (activeSlot != null) p.onAccent else if (a.flipScore >= 70) p.positive else if (a.flipScore >= 45) p.warning else p.textMuted,
                if (activeSlot != null) p.warning else if (a.flipScore >= 70) p.positiveSoft else if (a.flipScore >= 45) p.warningSoft else p.surfaceAlt,
                sizeSp = 10.5f
            )
        )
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
            setPadding(UiTheme.dp(context, 14f), UiTheme.dp(context, 4f), UiTheme.dp(context, 14f), UiTheme.dp(context, 22f))
        }

        // Active Locked Trade Banner
        if (activeSlot != null) {
            val lockBanner = UiTheme.col(context).apply {
                background = UiTheme.roundedBg(context, p.warningSoft, 14f, UiTheme.withAlpha(p.warning, 0x99), 1.25f)
                setPadding(UiTheme.dp(context, 13f), UiTheme.dp(context, 11f), UiTheme.dp(context, 13f), UiTheme.dp(context, 11f))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, bottom = 12f)
            }
            val topLine = UiTheme.row(context)
            topLine.addView(
                ImageView(context).apply {
                    layoutParams = LinearLayout.LayoutParams(UiTheme.dp(context, 15f), UiTheme.dp(context, 15f))
                        .margins(context, right = 6f)
                    setImageResource(R.drawable.ic_lock)
                    imageTintList = ColorStateList.valueOf(p.warning)
                }
            )
            topLine.addView(
                UiTheme.label(
                    context,
                    if (isLocked) "TRADE LOCKED • ${activeSlot.status.label.uppercase(Locale.US)}"
                    else "EDITING LOCKED TRADE",
                    11f,
                    p.warning,
                    bold = true
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
            )
            if (isLocked) {
                topLine.addView(
                    UiTheme.pillButton(
                        context, "Edit Lock", p.warning, p.surface, p.ripple,
                        UiTheme.withAlpha(p.warning, 0x80),
                        sizeSp = 10.5f, horizPadDp = 9f, vertPadDp = 4f
                    ) {
                        editingLockedSlotId = activeSlot.slotId
                        lastShellSig = ""
                        render(palette)
                    }
                )
            } else {
                topLine.addView(
                    UiTheme.pillButton(
                        context, "Cancel", p.textMuted, p.surface, p.ripple,
                        sizeSp = 10.5f, horizPadDp = 8f, vertPadDp = 4f
                    ) {
                        editingLockedSlotId = null
                        lastShellSig = ""
                        render(palette)
                    }.apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).margins(context, right = 5f)
                    }
                )
                topLine.addView(
                    UiTheme.pillButton(
                        context, "Save Lock", p.onAccent, p.warning, p.ripple,
                        sizeSp = 10.5f, horizPadDp = 9f, vertPadDp = 4f
                    ) {
                        val b = GeMath.parseGpInput(buyInput?.text?.toString() ?: "") ?: activeSlot.buyPrice
                        val s = GeMath.parseGpInput(sellInput?.text?.toString() ?: "") ?: activeSlot.targetSellPrice
                        val q = (GeMath.parseGpInput(qtyInput?.text?.toString() ?: "") ?: activeSlot.qty.toLong()).toInt().coerceAtLeast(1)
                        editingLockedSlotId = null
                        controller.updateSlotPrices(activeSlot.slotId, b, s, q)
                        Toast.makeText(context, "Updated locked prices for ${activeSlot.itemName}", Toast.LENGTH_SHORT).show()
                    }
                )
            }
            lockBanner.addView(topLine)

            lockBanner.addView(
                UiTheme.label(
                    context,
                    "Locked at ${GeMath.formatGp(activeSlot.buyPrice)} → ${GeMath.formatGp(activeSlot.targetSellPrice)} (×${GeMath.formatGp(activeSlot.qty.toLong())}). Live Wiki sync will NOT overwrite these prices.",
                    11f,
                    p.textPrimary,
                    tabular = true
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).margins(context, top = 5f)
                }
            )

            val deltaTv = UiTheme.label(context, "", 10.5f, p.textSecondary, tabular = true).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 4f)
            }
            liveDeltaTv = deltaTv
            updateLiveDeltaText(activeSlot, a)
            lockBanner.addView(deltaTv)

            body.addView(lockBanner)
        } else {
            liveDeltaTv = null
        }

        // Profit Hero Card + Cost Breakdown Bar
        val profitCard = UiTheme.col(context).apply {
            background = UiTheme.roundedBg(context, p.surface, 16f, UiTheme.withAlpha(p.positive, 0x66), 1.25f)
            setPadding(UiTheme.dp(context, 14f), UiTheme.dp(context, 13f), UiTheme.dp(context, 14f), UiTheme.dp(context, 13f))
        }
        val pTop = UiTheme.row(context)
        pTop.addView(
            UiTheme.label(
                context,
                if (activeSlot != null) "LOCKED NET PROFIT (POST-TAX)" else "EST. NET PROFIT (POST-TAX)",
                10f,
                p.textMuted,
                bold = true
            )
        )
        pTop.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        val roiB = UiTheme.badge(context, "0.00% ROI", p.positive, p.positiveSoft, sizeSp = 10.5f)
        roiBadgeTv = roiB
        pTop.addView(roiB)
        profitCard.addView(pTop)

        val pVal = UiTheme.label(context, "+0 GP", 26f, p.positive, bold = true, tabular = true).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 4f)
        }
        profitValueTv = pVal
        profitCard.addView(pVal)

        val bar = CostBreakdownBar(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                UiTheme.dp(context, 10f)
            ).margins(context, top = 10f)
        }
        breakdownBar = bar
        profitCard.addView(bar)

        val legend = UiTheme.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 6f)
        }
        legend.addView(dotLabel("Buy", p.info, p))
        legend.addView(dotLabel("2% Tax", p.negative, p))
        legend.addView(dotLabel("Profit", p.positive, p))
        legend.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        val gph = UiTheme.label(context, "0/hr", 11f, p.textSecondary, bold = true, tabular = true)
        gpHourTv = gph
        legend.addView(gph)
        profitCard.addView(legend)
        body.addView(profitCard)

        // Multi-Timeframe Technical Analysis, Anomaly Detection & 7d/30d/90d Chart
        taContainer = UiTheme.col(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 12f)
        }
        lastTaSig = ""
        body.addView(taContainer)

        // Inputs Card (supports 11m / 500k shorthand; disabled while locked!)
        val inputsCard = UiTheme.col(context).apply {
            background = UiTheme.roundedBg(
                context, p.surface, 14f,
                if (isLocked) UiTheme.withAlpha(p.warning, 0x66) else p.border, 1f
            )
            setPadding(UiTheme.dp(context, 13f), UiTheme.dp(context, 12f), UiTheme.dp(context, 13f), UiTheme.dp(context, 12f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 12f)
        }
        inputsCard.addView(
            UiTheme.label(
                context,
                if (isLocked) "LOCKED OFFER PRICES (TAP \"EDIT LOCK\" ABOVE TO CHANGE)"
                else "OFFER SETUP (SUPPORTS K / M / B)",
                10f,
                if (isLocked) p.warning else p.textMuted,
                bold = true
            )
        )

        val priceRow = UiTheme.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 8f)
        }
        val bInput = makeGpField(p, if (isLocked) "Locked Buy" else "Buy Offer", a.item.low.toString(), p.info, !isLocked)
        val sInput = makeGpField(p, if (isLocked) "Locked Sell Target" else "Sell Offer", a.item.high.toString(), p.accent, !isLocked)
        buyInput = bInput.second
        sellInput = sInput.second
        priceRow.addView(bInput.first.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .margins(context, right = 8f)
        })
        priceRow.addView(sInput.first.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        inputsCard.addView(priceRow)

        // Quick price presets (only shown when unlocked so live prices can't accidentally overwrite lock)
        if (!isLocked) {
            val pricePresets = UiTheme.row(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 8f)
            }
            val presets = listOf(
                "Insta Low/High" to {
                    val live = controller.getSelectedAnalyzed()?.item ?: a.item
                    setFields(live.low, live.high)
                },
                "+1 / -1 GP" to {
                    val live = controller.getSelectedAnalyzed() ?: a
                    setFields(live.suggestedBuy, live.suggestedSell)
                },
                "Break-Even" to {
                    val b = GeMath.parseGpInput(buyInput?.text?.toString() ?: "") ?: a.item.low
                    setFields(b, GeMath.calcBreakEvenSell(b, a.item.taxExempt))
                }
            )
            for ((idx, pair) in presets.withIndex()) {
                pricePresets.addView(
                    UiTheme.pillButton(
                        context, pair.first, p.textSecondary, p.surfaceAlt, p.ripple, p.border,
                        sizeSp = 10.5f, horizPadDp = 9f, vertPadDp = 5f, onClick = pair.second
                    ).apply {
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                            .margins(context, right = if (idx < presets.lastIndex) 6f else 0f)
                    }
                )
            }
            inputsCard.addView(pricePresets)
        }

        // Quantity input
        val qPair = makeGpField(p, if (isLocked) "Locked Quantity" else "Quantity", a.item.limit.toString(), p.textPrimary, !isLocked)
        qtyInput = qPair.second
        inputsCard.addView(
            qPair.first.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 10f)
            }
        )

        val lInfo = UiTheme.label(context, "4h Limit: ${GeMath.formatGp(a.item.limit.toLong())}", 10.5f, p.textMuted, tabular = true).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 3f)
        }
        limitInfoTv = lInfo
        inputsCard.addView(lInfo)

        if (!isLocked) {
            val qtyPresets = UiTheme.row(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 8f)
            }
            val qBtns = listOf(
                "Full 4h" to { setQty(a.item.limit) },
                "Slot Budg." to {
                    val b = (GeMath.parseGpInput(buyInput?.text?.toString() ?: "") ?: a.item.low).coerceAtLeast(1L)
                    setQty((controller.settings.slotBudgetGp / b).toInt().coerceIn(1, a.item.limit))
                },
                "Max Stack" to {
                    val b = (GeMath.parseGpInput(buyInput?.text?.toString() ?: "") ?: a.item.low).coerceAtLeast(1L)
                    setQty((controller.settings.capitalGp / b).toInt().coerceIn(1, a.item.limit))
                },
                "50%" to { setQty((a.item.limit / 2).coerceAtLeast(1)) }
            )
            for ((idx, pair) in qBtns.withIndex()) {
                qtyPresets.addView(
                    UiTheme.pillButton(
                        context, pair.first, p.textSecondary, p.surfaceAlt, p.ripple, p.border,
                        sizeSp = 10.5f, horizPadDp = 6f, vertPadDp = 5f, onClick = pair.second
                    ).apply {
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                            .margins(context, right = if (idx < qBtns.lastIndex) 5f else 0f)
                    }
                )
            }
            inputsCard.addView(qtyPresets)
        }
        body.addView(inputsCard)

        // Attach live recalculation watchers
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (!suppressWatchers) {
                    val cur = controller.getSelectedAnalyzed() ?: return
                    val slot = controller.getActiveSlotForItem(cur.item.id)
                    recalculate(cur, slot, slot != null && editingLockedSlotId != slot.slotId)
                }
            }
        }
        buyInput?.addTextChangedListener(watcher)
        sellInput?.addTextChangedListener(watcher)
        qtyInput?.addTextChangedListener(watcher)

        // Details breakdown grid
        val detailCard = UiTheme.col(context).apply {
            background = UiTheme.roundedBg(context, p.surface, 14f, p.border, 1f)
            setPadding(UiTheme.dp(context, 13f), UiTheme.dp(context, 11f), UiTheme.dp(context, 13f), UiTheme.dp(context, 11f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 12f)
        }
        val row1 = statPairRow(p, "Total Investment", "GE Tax (2% Sell)")
        investTv = row1.second
        taxTv = row1.third
        detailCard.addView(row1.first)

        val sub1 = UiTheme.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 2f, bottom = 8f)
        }
        val afB = UiTheme.label(context, "", 10.5f, p.positive, tabular = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val txU = UiTheme.label(context, "", 10.5f, p.negative, tabular = true).apply {
            gravity = Gravity.END
        }
        affordBadgeTv = afB
        taxUnitTv = txU
        sub1.addView(afB)
        sub1.addView(txU)
        detailCard.addView(sub1)

        detailCard.addView(UiTheme.divider(context, p.border))

        val r2 = kvRow(p, "Net Sale Proceeds")
        proceedsTv = r2.second
        detailCard.addView(r2.first)

        val r3 = kvRow(p, "Break-Even Sell Price")
        breakEvenTv = r3.second
        detailCard.addView(r3.first)

        val r4 = kvRow(p, "True Profit / Item")
        unitProfitTv = r4.second
        detailCard.addView(r4.first)

        val r5 = kvRow(p, "Est. Buy Fill (Low)")
        estBuyTv = r5.second
        detailCard.addView(r5.first)

        val r6 = kvRow(p, "Est. Sell Fill (High)")
        estSellTv = r6.second
        detailCard.addView(r6.first)

        body.addView(detailCard)

        // Volume flow card
        val volCard = UiTheme.col(context).apply {
            background = UiTheme.roundedBg(context, p.surface, 14f, p.border, 1f)
            setPadding(UiTheme.dp(context, 13f), UiTheme.dp(context, 11f), UiTheme.dp(context, 13f), UiTheme.dp(context, 11f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 12f)
        }
        volCard.addView(UiTheme.label(context, "24H DIRECTIONAL VOLUME FLOW", 10f, p.textMuted, bold = true))
        val vBar = VolumeFlowBar(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                UiTheme.dp(context, 10f)
            ).margins(context, top = 8f)
        }
        volumeBar = vBar
        volCard.addView(vBar)
        val vStats = UiTheme.label(context, "", 11f, p.textSecondary, tabular = true).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 6f)
        }
        volStatsTv = vStats
        volCard.addView(vStats)
        body.addView(volCard)

        // Scenarios card (read-only when locked!)
        val scenCard = UiTheme.col(context).apply {
            background = UiTheme.roundedBg(context, p.surface, 14f, p.border, 1f)
            setPadding(UiTheme.dp(context, 13f), UiTheme.dp(context, 11f), UiTheme.dp(context, 13f), UiTheme.dp(context, 11f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 12f)
        }
        scenCard.addView(
            UiTheme.label(
                context,
                if (isLocked) "ALTERNATIVE PRICE SCENARIOS (REFERENCE)" else "AGGRESSION SCENARIOS",
                10f,
                p.textMuted,
                bold = true
            )
        )
        val sCol = UiTheme.col(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 6f)
        }
        scenariosCol = sCol
        scenCard.addView(sCol)
        body.addView(scenCard)

        // Bottom CTAs
        val ctaRow = UiTheme.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 14f)
        }
        ctaRow.addView(
            UiTheme.pillButton(
                context,
                "Mark 4h Limit",
                p.textPrimary,
                p.surface,
                p.ripple,
                p.border,
                sizeSp = 12.5f,
                vertPadDp = 11f
            ) {
                controller.markLimitHit(a.item.id, a.item.name)
                Toast.makeText(context, "4h timer started for ${a.item.name}", Toast.LENGTH_SHORT).show()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .margins(context, right = 8f)
            }
        )

        if (activeSlot != null) {
            ctaRow.addView(
                UiTheme.pillButton(
                    context,
                    "Complete & Log Profit",
                    p.onAccent,
                    p.positive,
                    p.ripple,
                    sizeSp = 12.5f,
                    vertPadDp = 11f
                ) {
                    showCompleteDialog(activeSlot)
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.35f)
                }
            )
        } else {
            ctaRow.addView(
                UiTheme.pillButton(
                    context,
                    "Lock & Start Trade",
                    p.onAccent,
                    p.accent,
                    p.ripple,
                    sizeSp = 12.5f,
                    vertPadDp = 11f
                ) {
                    val buyP = GeMath.parseGpInput(buyInput?.text?.toString() ?: "") ?: a.item.low
                    val sellP = GeMath.parseGpInput(sellInput?.text?.toString() ?: "") ?: a.item.high
                    val q = (GeMath.parseGpInput(qtyInput?.text?.toString() ?: "") ?: 1L).toInt().coerceAtLeast(1)
                    val ok = controller.addOrUpdateSlot(
                        itemId = a.item.id,
                        itemName = a.item.name,
                        qty = q,
                        buyPrice = buyP,
                        targetSellPrice = sellP,
                        taxExempt = a.item.taxExempt
                    )
                    if (ok) {
                        Toast.makeText(context, "Locked ${a.item.name} trade in GE Slots!", Toast.LENGTH_SHORT).show()
                        onSentToSlot()
                    } else {
                        Toast.makeText(context, "All ${controller.settings.maxSlots} GE slots are occupied.", Toast.LENGTH_SHORT).show()
                    }
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.35f)
                }
            )
        }
        body.addView(ctaRow)

        scroll.addView(body)
        view.addView(scroll)
    }

    private fun renderTaCard(p: Palette, a: AnalyzedItem, history: ItemHistory?, isLocked: Boolean) {
        val host = taContainer ?: return
        val loading = controller.isHistoryLoading(a.item.id)
        val tr = a.technical
        val sig = "${p.bg}|${p.accent}|${a.item.id}|$selectedChartDays|$loading|${history?.fetchedAtMillis ?: 0L}|${tr.verdict.name}|${tr.riskScore}|$isLocked|${a.item.low}:${a.item.high}"
        if (sig == lastTaSig && host.childCount > 0) return
        lastTaSig = sig

        host.removeAllViews()

        val (vColor, vBg) = when (tr.verdict) {
            TradeVerdict.STRONG_FLIP -> p.positive to p.positiveSoft
            TradeVerdict.GOOD_FLIP -> p.info to p.infoSoft
            TradeVerdict.CAUTION -> p.warning to p.warningSoft
            TradeVerdict.AVOID_SPIKE, TradeVerdict.AVOID_FALLING -> p.negative to p.negativeSoft
            TradeVerdict.WAIT_DATA -> p.textMuted to p.surfaceAlt
        }
        val borderColor = when (tr.verdict) {
            TradeVerdict.AVOID_SPIKE, TradeVerdict.AVOID_FALLING -> UiTheme.withAlpha(p.negative, 0x99)
            TradeVerdict.CAUTION -> UiTheme.withAlpha(p.warning, 0x77)
            else -> p.border
        }

        val card = UiTheme.col(context).apply {
            background = UiTheme.roundedBg(context, p.surface, 14f, borderColor, 1.2f)
            setPadding(UiTheme.dp(context, 13f), UiTheme.dp(context, 11f), UiTheme.dp(context, 13f), UiTheme.dp(context, 11f))
        }

        // Top row: AI Verdict badge + Regime + Refresh button
        val topRow = UiTheme.row(context)
        topRow.addView(UiTheme.badge(context, tr.verdict.label.uppercase(Locale.US), vColor, vBg, sizeSp = 9.5f))
        topRow.addView(
            UiTheme.badge(context, tr.regime.label, p.textSecondary, p.surfaceAlt, sizeSp = 9.5f).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, left = 5f)
            }
        )
        topRow.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        topRow.addView(
            UiTheme.pillButton(
                context,
                if (loading) "Loading…" else "↻ TA",
                p.textSecondary,
                p.surfaceAlt,
                p.ripple,
                p.border,
                sizeSp = 10f,
                horizPadDp = 8f,
                vertPadDp = 4f
            ) {
                controller.ensureHistoryForItem(a.item.id, force = true)
            }
        )
        card.addView(topRow)

        // Timeframe tabs: 7D | 30D | 90D
        val tfRow = UiTheme.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 8f)
        }
        tfRow.addView(
            UiTheme.label(context, "PRICE TREND & ANOMALIES", 9.5f, p.textMuted, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        listOf(7, 30, 90).forEachIndexed { idx, days ->
            val active = selectedChartDays == days
            tfRow.addView(
                UiTheme.pillButton(
                    context,
                    "${days}D",
                    if (active) p.onAccent else p.textMuted,
                    if (active) p.accent else p.surfaceAlt,
                    p.ripple,
                    sizeSp = 10f,
                    horizPadDp = 8f,
                    vertPadDp = 3f
                ) {
                    selectedChartDays = days
                    renderTaCard(p, a, controller.getHistoryForItem(a.item.id), isLocked)
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).margins(context, left = if (idx == 0) 0f else 4f)
                }
            )
        }
        card.addView(tfRow)

        // Chart View
        val chartPoints = when {
            history == null -> emptyList()
            selectedChartDays == 7 -> if (history.hourly.size >= 16) history.hourly.takeLast(168) else history.sixHourly.takeLast(28)
            selectedChartDays == 30 -> if (history.sixHourly.size >= 12) history.sixHourly.takeLast(120) else history.hourly
            else -> history.sixHourly.takeLast(360)
        }
        val medLine = when (selectedChartDays) {
            7 -> tr.median7d
            else -> tr.median30d ?: tr.median7d
        }
        val liveMid = if (a.item.low > 0L && a.item.high > 0L) (a.item.low + a.item.high) / 2L else a.item.low
        val chart = PriceHistoryChart(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                UiTheme.dp(context, 148f)
            ).margins(context, top = 6f)
        }
        chart.setData(
            pts = chartPoints,
            liveMid = liveMid,
            median = medLine,
            lineCol = p.info,
            maCol = p.accent,
            spikeCol = p.negative,
            volCol = p.textMuted,
            textCol = p.textMuted,
            gridCol = p.border,
            liveCol = p.positive
        )
        card.addView(chart)

        // Compact 2x3 technical indicators grid
        val g1 = UiTheme.row(context).apply {
            background = UiTheme.roundedBg(context, p.surfaceAlt, 9f)
            setPadding(UiTheme.dp(context, 9f), UiTheme.dp(context, 7f), UiTheme.dp(context, 9f), UiTheme.dp(context, 7f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 8f)
        }
        g1.addView(taCell(p, "7D MEDIAN", tr.median7d?.let { GeMath.formatCompact(it.toLong()) } ?: "—", p.textPrimary))
        g1.addView(taCell(p, "30D MEDIAN", tr.median30d?.let { GeMath.formatCompact(it.toLong()) } ?: "—", p.textPrimary))
        g1.addView(
            taCell(
                p, "MOD. Z-SCORE",
                if (tr.hasDeepHistory) String.format(Locale.US, "%+.2f", tr.madZ7d) else "—",
                if (tr.madZ7d >= 2.2) p.negative else if (tr.madZ7d >= 1.5) p.warning else p.positive
            )
        )
        card.addView(g1)

        val g2 = UiTheme.row(context).apply {
            background = UiTheme.roundedBg(context, p.surfaceAlt, 9f)
            setPadding(UiTheme.dp(context, 9f), UiTheme.dp(context, 7f), UiTheme.dp(context, 9f), UiTheme.dp(context, 7f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 5f)
        }
        g2.addView(
            taCell(
                p, "RSI-14 (7D)",
                tr.rsi14_7d?.let { String.format(Locale.US, "%.0f", it) } ?: "—",
                when {
                    (tr.rsi14_7d ?: 50.0) >= 70.0 -> p.negative
                    (tr.rsi14_7d ?: 50.0) <= 30.0 -> p.warning
                    else -> p.positive
                }
            )
        )
        g2.addView(
            taCell(
                p, "30D RANGE %",
                tr.percentile30d?.let { "${(it * 100.0).toInt()}th" } ?: "—",
                if ((tr.percentile30d ?: 0.5) >= 0.85) p.negative else p.textPrimary
            )
        )
        g2.addView(
            taCell(
                p, "DROP RISK",
                "${tr.riskScore}%",
                when {
                    tr.riskScore >= 65 -> p.negative
                    tr.riskScore >= 45 -> p.warning
                    else -> p.positive
                }
            )
        )
        card.addView(g2)

        // Reason bullets
        for (reason in tr.reasons) {
            card.addView(
                UiTheme.label(context, "• $reason", 11f, if (tr.verdict in setOf(TradeVerdict.AVOID_SPIKE, TradeVerdict.AVOID_FALLING)) p.negative else p.textSecondary).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).margins(context, top = 4f)
                }
            )
        }

        // Safe Entry button if unlocked and spike/elevation detected
        if (!isLocked && tr.verdict in setOf(TradeVerdict.AVOID_SPIKE, TradeVerdict.CAUTION) && tr.safeBuyPrice < a.item.low) {
            card.addView(
                UiTheme.pillButton(
                    context,
                    "Use Safe Entry: ${GeMath.formatGp(tr.safeBuyPrice)} → ${GeMath.formatGp(tr.safeSellPrice)}",
                    p.onAccent,
                    p.warning,
                    p.ripple,
                    sizeSp = 11f,
                    horizPadDp = 10f,
                    vertPadDp = 6f
                ) {
                    setFields(tr.safeBuyPrice, tr.safeSellPrice)
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).margins(context, top = 8f)
                }
            )
        }

        host.addView(card)
    }

    private fun taCell(p: Palette, title: String, value: String, color: Int): LinearLayout {
        return UiTheme.col(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(UiTheme.label(context, title, 8.5f, p.textMuted, bold = true, singleLine = true))
            addView(UiTheme.label(context, value, 12.5f, color, bold = true, tabular = true, singleLine = true))
        }
    }

    private fun updateLiveDeltaText(slot: GeSlot?, a: AnalyzedItem) {
        val tv = liveDeltaTv ?: return
        if (slot == null) return
        val delta = SlotMarketDelta.compute(slot, a.item)
        val buyDir = when {
            delta.buyDeltaFromLive > 0L -> "live +${GeMath.formatCompact(delta.buyDeltaFromLive)}"
            delta.buyDeltaFromLive < 0L -> "live ${GeMath.formatCompact(delta.buyDeltaFromLive)}"
            else -> "at live"
        }
        val sellDir = when {
            delta.sellDeltaFromLive > 0L -> "live +${GeMath.formatCompact(delta.sellDeltaFromLive)}"
            delta.sellDeltaFromLive < 0L -> "live ${GeMath.formatCompact(delta.sellDeltaFromLive)}"
            else -> "at live"
        }
        val warn = if (slot.isBelowBreakEven) " • ⚠ Below break-even (${GeMath.formatGp(slot.breakEvenSell)})" else ""
        tv.text = "Live Low ${GeMath.formatGp(delta.liveLow)} ($buyDir) • High ${GeMath.formatGp(delta.liveHigh)} ($sellDir)$warn"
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
                editingLockedSlotId = null
                controller.completeSlot(slot.slotId, sellP, qty)
                Toast.makeText(context, "Trade completed & logged!", Toast.LENGTH_SHORT).show()
                onSentToSlot()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun setFields(buy: Long, sell: Long) {
        suppressWatchers = true
        buyInput?.setText(buy.toString())
        sellInput?.setText(sell.toString())
        suppressWatchers = false
        val cur = controller.getSelectedAnalyzed() ?: return
        val slot = controller.getActiveSlotForItem(cur.item.id)
        recalculate(cur, slot, slot != null && editingLockedSlotId != slot.slotId)
    }

    private fun setQty(qty: Int) {
        suppressWatchers = true
        qtyInput?.setText(qty.coerceAtLeast(1).toString())
        suppressWatchers = false
        val cur = controller.getSelectedAnalyzed() ?: return
        val slot = controller.getActiveSlotForItem(cur.item.id)
        recalculate(cur, slot, slot != null && editingLockedSlotId != slot.slotId)
    }

    private fun recalculate(a: AnalyzedItem, activeSlot: GeSlot?, isLocked: Boolean) {
        val p = palette
        val buyPrice = if (isLocked && activeSlot != null) activeSlot.buyPrice
        else (GeMath.parseGpInput(buyInput?.text?.toString() ?: "") ?: 0L).coerceAtLeast(0L)
        val sellPrice = if (isLocked && activeSlot != null) activeSlot.targetSellPrice
        else (GeMath.parseGpInput(sellInput?.text?.toString() ?: "") ?: 0L).coerceAtLeast(0L)
        val qtyLong = if (isLocked && activeSlot != null) activeSlot.qty.toLong()
        else (GeMath.parseGpInput(qtyInput?.text?.toString() ?: "") ?: 0L).coerceIn(0L, 1_000_000_000L)
        val qty = qtyLong.toInt()

        val taxPerUnit = GeMath.calcGeTax(sellPrice, a.item.taxExempt)
        val netSalePerUnit = sellPrice - taxPerUnit
        val unitMargin = netSalePerUnit - buyPrice
        val totalInvest = buyPrice * qtyLong
        val totalTax = taxPerUnit * qtyLong
        val totalProceeds = netSalePerUnit * qtyLong
        val netProfit = unitMargin * qtyLong
        val roiPct = if (buyPrice > 0L) (unitMargin.toDouble() / buyPrice.toDouble()) * 100.0 else 0.0
        val breakEven = GeMath.calcBreakEvenSell(buyPrice, a.item.taxExempt)

        val estBuy = GeMath.estimateOrderFill(a.item, qty, isBuy = true, customPrice = buyPrice, latestRefTimeSec = controller.latestRefTimeSec)
        val estSell = GeMath.estimateOrderFill(a.item, qty, isBuy = false, customPrice = sellPrice, latestRefTimeSec = controller.latestRefTimeSec)
        val rtHours = estBuy.hours + estSell.hours
        val gph = if (netProfit > 0L && rtHours.isFinite()) (netProfit.toDouble() / rtHours.coerceAtLeast(0.25)).toLong() else 0L

        val profitCol = if (netProfit >= 0L) p.positive else p.negative
        val profitBg = if (netProfit >= 0L) p.positiveSoft else p.negativeSoft

        profitValueTv?.text = "${GeMath.formatSignedGp(netProfit)} GP"
        profitValueTv?.setTextColor(profitCol)
        roiBadgeTv?.text = String.format(Locale.US, "%.2f%% ROI", roiPct)
        roiBadgeTv?.setTextColor(profitCol)
        roiBadgeTv?.background = UiTheme.roundedBg(context, profitBg, 8f)
        gpHourTv?.text = if (gph > 0L) "${GeMath.formatCompact(gph)}/hr est." else "—"

        breakdownBar?.setData(totalInvest, totalTax, netProfit, p.info, p.negative, profitCol, p.surfaceAlt)

        investTv?.text = "${GeMath.formatGp(totalInvest)} GP"
        taxTv?.text = "-${GeMath.formatGp(totalTax)} GP"
        taxUnitTv?.text = "${GeMath.formatGp(taxPerUnit)}/ea" + when {
            a.item.taxExempt -> " (exempt)"
            taxPerUnit >= GeMath.GE_TAX_CAP -> " (5M cap)"
            else -> ""
        }

        val stack = controller.settings.capitalGp
        if (totalInvest <= stack) {
            val pct = if (stack > 0L) ((totalInvest.toDouble() / stack.toDouble()) * 100.0).toInt() else 0
            affordBadgeTv?.text = "✓ ${pct}% of your stack"
            affordBadgeTv?.setTextColor(p.positive)
        } else {
            affordBadgeTv?.text = "Over stack by ${GeMath.formatCompact(totalInvest - stack)}"
            affordBadgeTv?.setTextColor(p.warning)
        }

        proceedsTv?.text = "${GeMath.formatGp(totalProceeds)} (${GeMath.formatGp(netSalePerUnit)}/ea)"
        breakEvenTv?.text = "${GeMath.formatGp(breakEven)} GP"
        breakEvenTv?.setTextColor(p.info)

        unitProfitTv?.text = "${GeMath.formatSignedGp(unitMargin)} GP"
        unitProfitTv?.setTextColor(if (unitMargin >= 0L) p.positive else p.negative)

        estBuyTv?.text = "${estBuy.ease.label} (~${GeMath.formatDurationHours(estBuy.hours)})"
        estBuyTv?.setTextColor(UiTheme.easeColor(p, estBuy.ease))
        estSellTv?.text = "${estSell.ease.label} (~${GeMath.formatDurationHours(estSell.hours)})"
        estSellTv?.setTextColor(UiTheme.easeColor(p, estSell.ease))

        limitInfoTv?.text = "4h Limit: ${GeMath.formatGp(a.item.limit.toLong())}" +
            if (qty > a.item.limit) " (exceeds 1× 4h limit)" else ""

        // Volume flow bar
        volumeBar?.setData(a.item.vol24hLow, a.item.vol24hHigh, p.info, p.accent, p.surfaceAlt)
        val total24 = (a.item.vol24hLow + a.item.vol24hHigh).coerceAtLeast(1L)
        val buyShare = ((a.item.vol24hLow.toDouble() / total24.toDouble()) * 100.0).toInt()
        volStatsTv?.text = "↓ Insta-sells: ${GeMath.formatCompact(a.item.vol24hLow)} ($buyShare%)  •  ↑ Insta-buys: ${GeMath.formatCompact(a.item.vol24hHigh)} (${100 - buyShare}%)"

        // Scenarios (read-only reference when locked so live taps can't overwrite lock)
        val scenCol = scenariosCol ?: return
        scenCol.removeAllViews()
        val scenarios = GeMath.buildScenarios(a.item, buyPrice, sellPrice, qty.coerceAtLeast(1), controller.latestRefTimeSec)
        for ((idx, sc) in scenarios.withIndex()) {
            val row = UiTheme.row(context).apply {
                background = UiTheme.rippleBg(
                    context,
                    if (idx == 1) p.accentSoft else p.surfaceAlt,
                    p.ripple,
                    10f,
                    if (idx == 1) UiTheme.withAlpha(p.accent, 0x66) else null,
                    1f
                )
                setPadding(UiTheme.dp(context, 10f), UiTheme.dp(context, 8f), UiTheme.dp(context, 10f), UiTheme.dp(context, 8f))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 6f)
                if (!isLocked) {
                    setOnClickListener { setFields(sc.buyPrice, sc.sellPrice) }
                }
            }
            val left = UiTheme.col(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            left.addView(UiTheme.label(context, sc.label, 12f, p.textPrimary, bold = true))
            left.addView(
                UiTheme.label(
                    context,
                    "${GeMath.formatGp(sc.buyPrice)} → ${GeMath.formatGp(sc.sellPrice)} • ~${GeMath.formatDurationHours(sc.buyEst.hours + sc.sellEst.hours)}",
                    10.5f,
                    p.textMuted,
                    tabular = true
                )
            )
            row.addView(left)

            val right = UiTheme.col(context).apply { gravity = Gravity.END }
            right.addView(
                UiTheme.label(
                    context,
                    GeMath.formatSignedGp(sc.netProfit),
                    12.5f,
                    if (sc.netProfit >= 0L) p.positive else p.negative,
                    bold = true,
                    tabular = true
                )
            )
            right.addView(
                UiTheme.label(
                    context,
                    String.format(Locale.US, "%.2f%% ROI", sc.roiPct),
                    10f,
                    p.textSecondary,
                    tabular = true
                )
            )
            row.addView(right)
            scenCol.addView(row)
        }
    }

    private fun makeGpField(
        p: Palette,
        title: String,
        initial: String,
        accentText: Int,
        editable: Boolean
    ): Pair<LinearLayout, EditText> {
        val col = UiTheme.col(context)
        col.addView(UiTheme.label(context, title, 10.5f, p.textMuted, bold = true))
        val et = EditText(context).apply {
            setText(initial)
            setTextColor(if (editable) accentText else p.textPrimary)
            setHintTextColor(p.textMuted)
            textSize = 14.5f
            isSingleLine = true
            isEnabled = editable
            isFocusable = editable
            isFocusableInTouchMode = editable
            fontFeatureSettings = "tnum"
            background = UiTheme.roundedBg(
                context,
                if (editable) p.surfaceAlt else UiTheme.withAlpha(p.warningSoft, 0x99),
                10f,
                if (editable) p.border else UiTheme.withAlpha(p.warning, 0x66),
                1f
            )
            setPadding(UiTheme.dp(context, 10f), UiTheme.dp(context, 8f), UiTheme.dp(context, 10f), UiTheme.dp(context, 8f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 4f)
        }
        col.addView(et)
        return col to et
    }

    private fun statPairRow(p: Palette, leftLabel: String, rightLabel: String): Triple<LinearLayout, TextView, TextView> {
        val row = UiTheme.row(context)
        val lCol = UiTheme.col(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        lCol.addView(UiTheme.label(context, leftLabel, 10f, p.textMuted, bold = true))
        val lVal = UiTheme.label(context, "0 GP", 14f, p.textPrimary, bold = true, tabular = true)
        lCol.addView(lVal)

        val rCol = UiTheme.col(context).apply {
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        rCol.addView(UiTheme.label(context, rightLabel, 10f, p.textMuted, bold = true))
        val rVal = UiTheme.label(context, "-0 GP", 14f, p.negative, bold = true, tabular = true)
        rCol.addView(rVal)

        row.addView(lCol)
        row.addView(rCol)
        return Triple(row, lVal, rVal)
    }

    private fun kvRow(p: Palette, key: String): Pair<LinearLayout, TextView> {
        val row = UiTheme.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 8f)
        }
        row.addView(
            UiTheme.label(context, key, 12f, p.textMuted).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        val v = UiTheme.label(context, "—", 12.5f, p.textPrimary, bold = true, tabular = true)
        row.addView(v)
        return row to v
    }

    private fun dotLabel(text: String, color: Int, p: Palette): LinearLayout {
        return UiTheme.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, right = 10f)
            val dot = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(UiTheme.dp(context, 7f), UiTheme.dp(context, 7f))
                    .margins(context, right = 4f)
                background = UiTheme.roundedBg(context, color, 4f)
            }
            addView(dot)
            addView(UiTheme.label(context, text, 10.5f, p.textMuted))
        }
    }
}
