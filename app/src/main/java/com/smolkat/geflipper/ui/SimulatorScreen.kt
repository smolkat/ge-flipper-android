package com.smolkat.geflipper.ui

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.smolkat.geflipper.core.AnalyzedItem
import com.smolkat.geflipper.core.GeMath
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
    private var lastThemeSig: String = ""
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
    private var headerTitleTv: TextView? = null
    private var headerSubTv: TextView? = null

    fun render(p: Palette) {
        palette = p
        val analyzed = controller.getSelectedAnalyzed() ?: return
        val themeSig = "${p.bg}|${p.accent}|${analyzed.item.id}|${analyzed.item.low}|${analyzed.item.high}"
        if (lastThemeSig != themeSig || view.childCount == 0) {
            val isNewItem = loadedItemId != analyzed.item.id
            val savedBuy = if (!isNewItem) buyInput?.text?.toString() else null
            val savedSell = if (!isNewItem) sellInput?.text?.toString() else null
            val savedQty = if (!isNewItem) qtyInput?.text?.toString() else null

            lastThemeSig = themeSig
            loadedItemId = analyzed.item.id
            buildLayout(p, analyzed)

            if (!isNewItem && savedBuy != null && savedSell != null && savedQty != null) {
                suppressWatchers = true
                buyInput?.setText(savedBuy)
                sellInput?.setText(savedSell)
                qtyInput?.setText(savedQty)
                suppressWatchers = false
            } else {
                applyDefaultValues(analyzed)
            }
        }
        recalculate(analyzed)
    }

    fun loadItemFresh(itemId: Int) {
        loadedItemId = -1
        lastThemeSig = ""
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

    private fun buildLayout(p: Palette, a: AnalyzedItem) {
        view.removeAllViews()
        view.setBackgroundColor(p.bg)

        // Header
        val header = UiTheme.row(context).apply {
            setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 14f), UiTheme.dp(context, 16f), UiTheme.dp(context, 8f))
        }
        val titleCol = UiTheme.col(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val tTv = UiTheme.label(context, a.item.name, 19f, p.textPrimary, bold = true)
        val sTv = UiTheme.label(
            context,
            "${a.item.category.label} • Live Low ${GeMath.formatGp(a.item.low)} / High ${GeMath.formatGp(a.item.high)}",
            11.5f,
            p.textMuted,
            tabular = true
        )
        headerTitleTv = tTv
        headerSubTv = sTv
        titleCol.addView(tTv)
        titleCol.addView(sTv)
        header.addView(titleCol)

        header.addView(
            UiTheme.badge(
                context,
                "Score ${a.flipScore}",
                if (a.flipScore >= 70) p.positive else if (a.flipScore >= 45) p.warning else p.textMuted,
                if (a.flipScore >= 70) p.positiveSoft else if (a.flipScore >= 45) p.warningSoft else p.surfaceAlt,
                sizeSp = 11f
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

        // Profit Hero Card + Cost Breakdown Bar
        val profitCard = UiTheme.col(context).apply {
            background = UiTheme.roundedBg(context, p.surface, 16f, UiTheme.withAlpha(p.positive, 0x66), 1.25f)
            setPadding(UiTheme.dp(context, 14f), UiTheme.dp(context, 13f), UiTheme.dp(context, 14f), UiTheme.dp(context, 13f))
        }
        val pTop = UiTheme.row(context)
        pTop.addView(UiTheme.label(context, "EST. NET PROFIT (POST-TAX)", 10f, p.textMuted, bold = true))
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

        // Inputs Card (supports 11m / 500k shorthand!)
        val inputsCard = UiTheme.col(context).apply {
            background = UiTheme.roundedBg(context, p.surface, 14f, p.border, 1f)
            setPadding(UiTheme.dp(context, 13f), UiTheme.dp(context, 12f), UiTheme.dp(context, 13f), UiTheme.dp(context, 12f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 12f)
        }
        inputsCard.addView(UiTheme.label(context, "OFFER SETUP (SUPPORTS K / M / B)", 10f, p.textMuted, bold = true))

        val priceRow = UiTheme.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 8f)
        }
        val bInput = makeGpField(p, "Buy Offer", a.item.low.toString(), p.info)
        val sInput = makeGpField(p, "Sell Offer", a.item.high.toString(), p.accent)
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

        // Quick price presets
        val pricePresets = UiTheme.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 8f)
        }
        val presets = listOf(
            "Insta Low/High" to {
                setFields(a.item.low, a.item.high)
            },
            "+1 / -1 GP" to {
                setFields(a.suggestedBuy, a.suggestedSell)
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

        // Quantity input
        val qPair = makeGpField(p, "Quantity", a.item.limit.toString(), p.textPrimary)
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

        // Qty presets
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
        body.addView(inputsCard)

        // Attach live recalculation watchers
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (!suppressWatchers) {
                    controller.getSelectedAnalyzed()?.let { recalculate(it) }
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

        // Scenarios card (Fast vs Current vs Patient)
        val scenCard = UiTheme.col(context).apply {
            background = UiTheme.roundedBg(context, p.surface, 14f, p.border, 1f)
            setPadding(UiTheme.dp(context, 13f), UiTheme.dp(context, 11f), UiTheme.dp(context, 13f), UiTheme.dp(context, 11f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 12f)
        }
        scenCard.addView(UiTheme.label(context, "AGGRESSION SCENARIOS", 10f, p.textMuted, bold = true))
        val sCol = UiTheme.col(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 6f)
        }
        scenariosCol = sCol
        scenCard.addView(sCol)
        body.addView(scenCard)

        // Send to GE Slot + Mark Limit CTAs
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
        ctaRow.addView(
            UiTheme.pillButton(
                context,
                "Start in GE Slot",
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
                    Toast.makeText(context, "Added ${a.item.name} to GE Slots!", Toast.LENGTH_SHORT).show()
                    onSentToSlot()
                } else {
                    Toast.makeText(context, "All ${controller.settings.maxSlots} GE slots are occupied.", Toast.LENGTH_SHORT).show()
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f)
            }
        )
        body.addView(ctaRow)

        scroll.addView(body)
        view.addView(scroll)
    }

    private fun setFields(buy: Long, sell: Long) {
        suppressWatchers = true
        buyInput?.setText(buy.toString())
        sellInput?.setText(sell.toString())
        suppressWatchers = false
        controller.getSelectedAnalyzed()?.let { recalculate(it) }
    }

    private fun setQty(qty: Int) {
        suppressWatchers = true
        qtyInput?.setText(qty.coerceAtLeast(1).toString())
        suppressWatchers = false
        controller.getSelectedAnalyzed()?.let { recalculate(it) }
    }

    private fun recalculate(a: AnalyzedItem) {
        val p = palette
        val buyPrice = (GeMath.parseGpInput(buyInput?.text?.toString() ?: "") ?: 0L).coerceAtLeast(0L)
        val sellPrice = (GeMath.parseGpInput(sellInput?.text?.toString() ?: "") ?: 0L).coerceAtLeast(0L)
        val qtyLong = (GeMath.parseGpInput(qtyInput?.text?.toString() ?: "") ?: 0L).coerceIn(0L, 1_000_000_000L)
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

        // Scenarios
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
                setOnClickListener { setFields(sc.buyPrice, sc.sellPrice) }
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

    private fun makeGpField(p: Palette, title: String, initial: String, accentText: Int): Pair<LinearLayout, EditText> {
        val col = UiTheme.col(context)
        col.addView(UiTheme.label(context, title, 10.5f, p.textMuted, bold = true))
        val et = EditText(context).apply {
            setText(initial)
            setTextColor(accentText)
            setHintTextColor(p.textMuted)
            textSize = 14.5f
            isSingleLine = true
            fontFeatureSettings = "tnum"
            background = UiTheme.roundedBg(context, p.surfaceAlt, 10f, p.border, 1f)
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
