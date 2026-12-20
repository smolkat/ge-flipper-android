package com.smolkat.geflipper.ui

import android.app.AlertDialog
import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.smolkat.geflipper.R
import com.smolkat.geflipper.core.AnalyzedItem
import com.smolkat.geflipper.core.GeMath
import com.smolkat.geflipper.core.ItemCategory
import com.smolkat.geflipper.core.RiskFlag
import com.smolkat.geflipper.core.SortOption
import com.smolkat.geflipper.core.WikiMappingItem
import com.smolkat.geflipper.data.FlipController
import com.smolkat.geflipper.data.SyncStatus
import com.smolkat.geflipper.ui.UiTheme.margins

class MarketScreen(
    private val context: Context,
    private val controller: FlipController,
    private val onOpenSimulator: (Int) -> Unit
) {
    val view: LinearLayout = UiTheme.col(context)

    private var palette: Palette = UiTheme.resolve(context, controller.settings.themeMode, controller.settings.accent)
    private var lastStructuralSig: String = ""
    private var statusBadgeRef: TextView? = null
    private var listContainer: LinearLayout? = null
    private var heroContainer: LinearLayout? = null
    private var filterChipRow: LinearLayout? = null
    private var catChipRow: LinearLayout? = null
    private var resetLimitsBtn: TextView? = null
    private var searchInput: EditText? = null
    private var sortBtn: TextView? = null

    private var limitCountdownRefs: MutableMap<Int, TextView> = HashMap()
    private var visibleLimit: Int = PAGE_SIZE
    private var lastFilterResetKey: String = ""

    fun render(p: Palette) {
        palette = p
        val filtered = controller.getFilteredItems()
        val filterResetKey = buildString {
            append(controller.filter.category.name).append('|')
            append(controller.filter.searchQuery).append('|')
            append(controller.filter.sortBy.name).append('|')
            append(controller.filter.profitableOnly).append('|')
            append(controller.filter.fitsStackOnly).append('|')
            append(controller.filter.fitsSlotOnly).append('|')
            append(controller.filter.fastOnly).append('|')
            append(controller.filter.hideLimitHit).append('|')
            append(controller.filter.safeTaOnly)
        }
        if (filterResetKey != lastFilterResetKey) {
            lastFilterResetKey = filterResetKey
            visibleLimit = PAGE_SIZE
        }

        val activeSlotsByItem = controller.getActiveSlotsByItem()
        val pageItems = filtered.take(visibleLimit)
        val sig = buildString {
            append(p.bg).append('|').append(p.accent).append('|')
            append(filterResetKey).append('|')
            append(visibleLimit).append('|').append(filtered.size).append('|')
            append(controller.syncStatus.name).append('|')
            append(controller.taScanStatus).append('|')
            append(controller.limits.keys.sorted().joinToString(",")).append('|')
            append(controller.favorites.sorted().joinToString(",")).append('|')
            append(controller.slots.joinToString(",") { "${it.itemId}:${it.status.name}:${it.buyPrice}:${it.targetSellPrice}:${it.qty}" }).append('|')
            append(pageItems.joinToString(",") { "${it.item.id}:${it.item.low}:${it.item.high}:${it.flipScore}:${it.technical.verdict.name}" })
        }

        val shellSig = "SHELL:${p.bg}|${p.accent}"
        if (view.childCount == 0 || !lastStructuralSig.startsWith(shellSig)) {
            buildShell(p)
        }

        if (lastStructuralSig == "$shellSig|$sig") {
            updateDynamicTexts()
            return
        }
        lastStructuralSig = "$shellSig|$sig"

        updateDynamicTexts()
        renderCategoryChips(p)
        renderFilterChips(p)
        renderHeroCard(p, controller.getTopOpportunity(), filtered)
        renderItemList(p, filtered, pageItems, activeSlotsByItem)
    }

    fun updateDynamicTexts() {
        val p = palette
        val statusText = when (controller.syncStatus) {
            SyncStatus.SYNCING -> "Syncing…"
            SyncStatus.LIVE -> {
                val base = if (controller.lastSyncMillis > 0L) {
                    val ageSec = ((System.currentTimeMillis() - controller.lastSyncMillis) / 1000L).coerceAtLeast(0L)
                    "Live • ${GeMath.formatAgeSeconds(ageSec)}"
                } else {
                    "Live Wiki"
                }
                if (controller.taScanStatus.isNotEmpty() && !controller.taScanStatus.startsWith("TA ready")) {
                    "$base • ${controller.taScanStatus}"
                } else base
            }
            SyncStatus.OFFLINE -> "Offline"
            SyncStatus.SNAPSHOT -> "Snapshot"
        }
        val statusCol = when (controller.syncStatus) {
            SyncStatus.LIVE -> p.positive
            SyncStatus.SYNCING -> p.info
            SyncStatus.OFFLINE -> p.warning
            SyncStatus.SNAPSHOT -> p.textMuted
        }
        val statusBg = when (controller.syncStatus) {
            SyncStatus.LIVE -> p.positiveSoft
            SyncStatus.SYNCING -> p.infoSoft
            SyncStatus.OFFLINE -> p.warningSoft
            SyncStatus.SNAPSHOT -> p.surfaceAlt
        }
        statusBadgeRef?.apply {
            text = statusText
            setTextColor(statusCol)
            background = UiTheme.roundedBg(context, statusBg, 8f)
        }

        val now = System.currentTimeMillis()
        for ((itemId, tv) in limitCountdownRefs) {
            val entry = controller.limits[itemId]
            if (entry != null && entry.resetAtMillis > now) {
                tv.text = "Limit: ${GeMath.formatCountdownMs(entry.resetAtMillis - now)}"
            }
        }
    }

    private fun buildShell(p: Palette) {
        view.removeAllViews()
        view.setBackgroundColor(p.bg)
        limitCountdownRefs.clear()

        // Top header bar
        val header = UiTheme.row(context).apply {
            setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 12f), UiTheme.dp(context, 16f), UiTheme.dp(context, 8f))
        }
        val titleCol = UiTheme.col(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleRow = UiTheme.row(context)
        titleRow.addView(UiTheme.label(context, "GEFlipper", 20f, p.textPrimary, bold = true))
        val statusCol = when (controller.syncStatus) {
            SyncStatus.LIVE -> p.positive
            SyncStatus.SYNCING -> p.info
            SyncStatus.OFFLINE -> p.warning
            SyncStatus.SNAPSHOT -> p.textMuted
        }
        val statusBg = when (controller.syncStatus) {
            SyncStatus.LIVE -> p.positiveSoft
            SyncStatus.SYNCING -> p.infoSoft
            SyncStatus.OFFLINE -> p.warningSoft
            SyncStatus.SNAPSHOT -> p.surfaceAlt
        }
        val badge = UiTheme.badge(context, "Snapshot", statusCol, statusBg, sizeSp = 10f).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, left = 8f)
        }
        statusBadgeRef = badge
        titleRow.addView(badge)
        titleCol.addView(titleRow)

        val capText = "Stack ${GeMath.formatCompact(controller.settings.capitalGp)} • ${GeMath.formatCompact(controller.settings.slotBudgetGp)}/slot"
        titleCol.addView(
            UiTheme.label(context, capText, 11.5f, p.textMuted, tabular = true).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 2f)
            }
        )
        header.addView(titleCol)

        val addBtn = UiTheme.iconCircleButton(
            context, R.drawable.ic_add, p.textPrimary, p.surface, p.ripple, 38f
        ) {
            showAddItemDialog()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(UiTheme.dp(context, 38f), UiTheme.dp(context, 38f))
                .margins(context, right = 8f)
        }
        header.addView(addBtn)

        val refreshBtn = UiTheme.iconCircleButton(
            context, R.drawable.ic_refresh, p.onAccent, p.accent, p.ripple, 38f
        ) {
            controller.syncMarket { ok, msg ->
                if (!ok) Toast.makeText(context, "Sync failed: $msg", Toast.LENGTH_SHORT).show()
            }
        }
        header.addView(refreshBtn)
        view.addView(header)

        // Scrollable content body
        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            isVerticalScrollBarEnabled = false
        }
        val body = UiTheme.col(context).apply {
            setPadding(UiTheme.dp(context, 14f), UiTheme.dp(context, 2f), UiTheme.dp(context, 14f), UiTheme.dp(context, 18f))
        }

        heroContainer = UiTheme.col(context)
        body.addView(heroContainer)

        // Category chip scroller
        val catScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 12f)
        }
        catChipRow = UiTheme.row(context)
        catScroll.addView(catChipRow)
        body.addView(catScroll)

        // Search + Sort row
        val searchRow = UiTheme.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 10f)
        }
        val search = EditText(context).apply {
            hint = "Search items…"
            setHintTextColor(p.textMuted)
            setTextColor(p.textPrimary)
            textSize = 13f
            isSingleLine = true
            setText(controller.filter.searchQuery)
            background = UiTheme.roundedBg(context, p.surface, 10f, p.border, 1f)
            setPadding(UiTheme.dp(context, 12f), UiTheme.dp(context, 9f), UiTheme.dp(context, 12f), UiTheme.dp(context, 9f))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .margins(context, right = 8f)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    val q = s?.toString() ?: ""
                    if (q != controller.filter.searchQuery) {
                        controller.updateFilter { it.copy(searchQuery = q) }
                    }
                }
            })
        }
        searchInput = search
        searchRow.addView(search)

        val sBtn = UiTheme.pillButton(
            context,
            "Sort: ${controller.filter.sortBy.label} ▾",
            p.textPrimary,
            p.surface,
            p.ripple,
            p.border,
            sizeSp = 11.5f,
            horizPadDp = 10f,
            vertPadDp = 9f
        ) {
            showSortDialog()
        }
        sortBtn = sBtn
        searchRow.addView(sBtn)
        body.addView(searchRow)

        // Secondary filter chip row
        val filtScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 8f)
        }
        filterChipRow = UiTheme.row(context)
        filtScroll.addView(filterChipRow)
        body.addView(filtScroll)

        // Reset Limits button
        resetLimitsBtn = UiTheme.pillButton(
            context,
            "Reset 4h Limits",
            p.warning,
            p.warningSoft,
            p.ripple,
            UiTheme.withAlpha(p.warning, 0x66),
            sizeSp = 11f,
            horizPadDp = 10f,
            vertPadDp = 6f
        ) {
            controller.clearAllLimits()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 8f)
            visibility = View.GONE
        }
        body.addView(resetLimitsBtn)

        // Item list container
        listContainer = UiTheme.col(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 10f)
        }
        body.addView(listContainer)

        scroll.addView(body)
        view.addView(scroll)
    }

    private fun renderCategoryChips(p: Palette) {
        val row = catChipRow ?: return
        row.removeAllViews()
        for (cat in ItemCategory.values()) {
            val active = controller.filter.category == cat
            val chip = UiTheme.pillButton(
                context,
                cat.label,
                if (active) p.onAccent else p.textSecondary,
                if (active) p.accent else p.surface,
                p.ripple,
                if (active) null else p.border,
                sizeSp = 11.5f,
                horizPadDp = 11f,
                vertPadDp = 6f
            ) {
                controller.updateFilter { it.copy(category = cat) }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, right = 6f)
            }
            row.addView(chip)
        }
    }

    private fun renderFilterChips(p: Palette) {
        val row = filterChipRow ?: return
        row.removeAllViews()
        sortBtn?.text = "Sort: ${controller.filter.sortBy.label} ▾"

        val f = controller.filter
        val defs = listOf(
            Triple("Safe TA", f.safeTaOnly) { controller.updateFilter { it.copy(safeTaOnly = !it.safeTaOnly) } },
            Triple("Profitable", f.profitableOnly) { controller.updateFilter { it.copy(profitableOnly = !it.profitableOnly) } },
            Triple("Fits Slot", f.fitsSlotOnly) { controller.updateFilter { it.copy(fitsSlotOnly = !it.fitsSlotOnly) } },
            Triple("Fits Stack", f.fitsStackOnly) { controller.updateFilter { it.copy(fitsStackOnly = !it.fitsStackOnly) } },
            Triple("Fast ≤4h", f.fastOnly) { controller.updateFilter { it.copy(fastOnly = !it.fastOnly) } },
            Triple("Hide Limit", f.hideLimitHit) { controller.updateFilter { it.copy(hideLimitHit = !it.hideLimitHit) } }
        )

        for ((label, active, onClick) in defs) {
            val chip = UiTheme.pillButton(
                context,
                if (active) "✓ $label" else label,
                if (active) p.accent else p.textMuted,
                if (active) p.accentSoft else p.surface,
                p.ripple,
                if (active) UiTheme.withAlpha(p.accent, 0x80) else p.border,
                sizeSp = 11f,
                horizPadDp = 9f,
                vertPadDp = 5f,
                onClick = onClick
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, right = 6f)
            }
            row.addView(chip)
        }

        val limitCount = controller.limits.size
        resetLimitsBtn?.apply {
            visibility = if (limitCount > 0) View.VISIBLE else View.GONE
            text = "Reset $limitCount Active 4h Limit${if (limitCount > 1) "s" else ""}"
        }
    }

    private fun renderHeroCard(p: Palette, top: AnalyzedItem?, filtered: List<AnalyzedItem>) {
        val container = heroContainer ?: return
        container.removeAllViews()

        val card = UiTheme.col(context).apply {
            background = UiTheme.rippleBg(
                context,
                p.surface,
                p.ripple,
                16f,
                UiTheme.withAlpha(p.accent, 0x88),
                1.25f
            )
            setPadding(UiTheme.dp(context, 14f), UiTheme.dp(context, 12f), UiTheme.dp(context, 14f), UiTheme.dp(context, 12f))
            isClickable = top != null
            if (top != null) {
                UiTheme.attachPressScale(this)
                setOnClickListener { onOpenSimulator(top.item.id) }
            }
        }

        val topRow = UiTheme.row(context)
        topRow.addView(UiTheme.badge(context, "TOP PICK", p.onAccent, p.accent, sizeSp = 9.5f))
        if (top != null) {
            topRow.addView(
                UiTheme.badge(
                    context,
                    "Score ${top.flipScore}",
                    p.positive,
                    p.positiveSoft,
                    sizeSp = 9.5f
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).margins(context, left = 6f)
                }
            )
        }
        val spacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }
        topRow.addView(spacer)
        topRow.addView(UiTheme.label(context, "${filtered.size} shown", 10.5f, p.textMuted, tabular = true))
        card.addView(topRow)

        if (top != null) {
            val midRow = UiTheme.row(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 8f)
            }
            val leftCol = UiTheme.col(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            leftCol.addView(UiTheme.label(context, top.item.name, 16f, p.textPrimary, bold = true))
            val rangeText = "Buy ${GeMath.formatGp(top.suggestedBuy)}  →  Sell ${GeMath.formatGp(top.suggestedSell)}"
            leftCol.addView(
                UiTheme.label(context, rangeText, 11.5f, p.textMuted, tabular = true).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).margins(context, top = 2f)
                }
            )
            midRow.addView(leftCol)

            val rightCol = UiTheme.col(context).apply { gravity = Gravity.END }
            rightCol.addView(
                UiTheme.label(
                    context,
                    "${GeMath.formatSignedGp(top.maxProfit)} GP",
                    15f,
                    p.positive,
                    bold = true,
                    tabular = true
                )
            )
            rightCol.addView(
                UiTheme.label(
                    context,
                    "${String.format(java.util.Locale.US, "%.2f", top.roiPct)}% ROI • ${GeMath.formatCompact(top.gpPerHour.toLong())}/h",
                    10.5f,
                    p.textSecondary,
                    tabular = true
                )
            )
            midRow.addView(rightCol)
            card.addView(midRow)
        } else {
            card.addView(
                UiTheme.label(
                    context,
                    "No active profitable flips match your filters.",
                    13f,
                    p.textMuted
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).margins(context, top = 8f)
                }
            )
        }

        container.addView(card)
    }

    private fun renderItemList(
        p: Palette,
        allFiltered: List<AnalyzedItem>,
        pageItems: List<AnalyzedItem>,
        activeSlotsByItem: Map<Int, com.smolkat.geflipper.core.GeSlot>
    ) {
        val container = listContainer ?: return
        container.removeAllViews()
        limitCountdownRefs.clear()

        if (allFiltered.isEmpty()) {
            val empty = UiTheme.label(context, "No matching items. Try relaxing filters or tapping + to add any OSRS item.", 13f, p.textMuted).apply {
                gravity = Gravity.CENTER
                setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 32f), UiTheme.dp(context, 16f), UiTheme.dp(context, 32f))
            }
            container.addView(empty)
            return
        }

        for (a in pageItems) {
            container.addView(buildItemCard(p, a, activeSlotsByItem[a.item.id]))
        }

        val remaining = allFiltered.size - pageItems.size
        if (remaining > 0) {
            val nextBatch = remaining.coerceAtMost(PAGE_SIZE)
            val moreBtn = UiTheme.pillButton(
                context,
                "Show $nextBatch more ($remaining left of ${allFiltered.size})",
                p.accent,
                p.accentSoft,
                p.ripple,
                UiTheme.withAlpha(p.accent, 0x66),
                sizeSp = 12f,
                horizPadDp = 16f,
                vertPadDp = 10f
            ) {
                visibleLimit += PAGE_SIZE
                render(palette)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 4f, bottom = 6f)
            }
            container.addView(moreBtn)
        }
    }

    private fun buildItemCard(
        p: Palette,
        a: AnalyzedItem,
        activeSlot: com.smolkat.geflipper.core.GeSlot?
    ): View {
        val isProfitable = a.netMargin > 0L
        val card = UiTheme.col(context).apply {
            background = UiTheme.rippleBg(
                context,
                if (a.limitReached) UiTheme.withAlpha(p.surface, 0xBB) else p.surface,
                p.ripple,
                14f,
                when {
                    activeSlot != null -> UiTheme.withAlpha(p.warning, 0xAA)
                    a.limitReached -> UiTheme.withAlpha(p.warning, 0x55)
                    else -> p.border
                },
                if (activeSlot != null) 1.25f else 1f
            )
            setPadding(UiTheme.dp(context, 13f), UiTheme.dp(context, 11f), UiTheme.dp(context, 13f), UiTheme.dp(context, 11f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, bottom = 10f)
            alpha = if (a.limitReached) 0.78f else 1f
            isClickable = true
            UiTheme.attachPressScale(this)
            setOnClickListener { onOpenSimulator(a.item.id) }
        }

        // Header row: Name, category, score badge, star
        val head = UiTheme.row(context)
        val nameCol = UiTheme.col(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleLine = UiTheme.row(context)
        titleLine.addView(
            UiTheme.label(context, a.item.name, 14.5f, if (a.limitReached) p.textMuted else p.textPrimary, bold = true).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        nameCol.addView(titleLine)
        nameCol.addView(
            UiTheme.label(
                context,
                "${a.item.category.label} • Limit ${GeMath.formatGp(a.item.limit.toLong())} • Vol ${GeMath.formatCompact(a.totalVol24h)}",
                10.5f,
                p.textMuted,
                tabular = true
            )
        )
        head.addView(nameCol)

        val scoreColor = when {
            a.flipScore >= 70 -> p.positive
            a.flipScore >= 45 -> p.warning
            else -> p.textMuted
        }
        val scoreBg = when {
            a.flipScore >= 70 -> p.positiveSoft
            a.flipScore >= 45 -> p.warningSoft
            else -> p.surfaceAlt
        }
        head.addView(
            UiTheme.badge(context, "${a.flipScore}", scoreColor, scoreBg, sizeSp = 10.5f).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, right = 6f)
            }
        )

        val starBtn = UiTheme.iconCircleButton(
            context,
            if (a.isFavorite) R.drawable.ic_star else R.drawable.ic_star_outline,
            if (a.isFavorite) p.accent else p.textMuted,
            p.surfaceAlt,
            p.ripple,
            30f
        ) {
            controller.toggleFavorite(a.item.id)
        }
        head.addView(starBtn)
        card.addView(head)

        // Pinned locked-trade strip when an active GE slot exists for this item
        if (activeSlot != null) {
            val lockStrip = UiTheme.row(context).apply {
                background = UiTheme.roundedBg(context, p.warningSoft, 9f, UiTheme.withAlpha(p.warning, 0x77), 1f)
                setPadding(UiTheme.dp(context, 9f), UiTheme.dp(context, 6f), UiTheme.dp(context, 9f), UiTheme.dp(context, 6f))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 7f)
            }
            lockStrip.addView(
                android.widget.ImageView(context).apply {
                    layoutParams = LinearLayout.LayoutParams(UiTheme.dp(context, 13f), UiTheme.dp(context, 13f))
                        .margins(context, right = 5f)
                    setImageResource(R.drawable.ic_lock)
                    imageTintList = android.content.res.ColorStateList.valueOf(p.warning)
                }
            )
            lockStrip.addView(
                UiTheme.label(
                    context,
                    "LOCKED ${activeSlot.status.label.uppercase(java.util.Locale.US)}: ${GeMath.formatGp(activeSlot.buyPrice)} → ${GeMath.formatGp(activeSlot.targetSellPrice)} (×${GeMath.formatCompact(activeSlot.qty.toLong())})",
                    10.5f,
                    p.warning,
                    bold = true,
                    tabular = true,
                    singleLine = true
                ).apply {
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
            )
            card.addView(lockStrip)
        }

        // Metrics grid: Buy | Sell | Tax | Margin
        val grid = UiTheme.row(context).apply {
            background = UiTheme.roundedBg(context, p.surfaceAlt, 10f)
            setPadding(UiTheme.dp(context, 10f), UiTheme.dp(context, 7f), UiTheme.dp(context, 10f), UiTheme.dp(context, 7f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 8f)
        }
        grid.addView(metricCol("BUY (LOW)", GeMath.formatGp(a.item.low), p.info, p))
        grid.addView(metricCol("SELL (HIGH)", GeMath.formatGp(a.item.high), p.accent, p))
        grid.addView(metricCol("TAX", GeMath.formatCompact(a.taxPerUnit), p.negative, p))
        grid.addView(
            metricCol(
                "NET MARGIN",
                GeMath.formatSignedGp(a.netMargin),
                if (isProfitable) p.positive else p.negative,
                p,
                endAlign = true
            )
        )
        card.addView(grid)

        // Timing & Max profit row
        val timingRow = UiTheme.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 8f)
        }
        val buyBadge = UiTheme.badge(
            context,
            "↓ ${GeMath.formatDurationHours(a.buyEst.hours)}",
            UiTheme.easeColor(p, a.buyEst.ease),
            UiTheme.easeBg(p, a.buyEst.ease),
            sizeSp = 10f
        )
        val sellBadge = UiTheme.badge(
            context,
            "↑ ${GeMath.formatDurationHours(a.sellEst.hours)}",
            UiTheme.easeColor(p, a.sellEst.ease),
            UiTheme.easeBg(p, a.sellEst.ease),
            sizeSp = 10f
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, left = 5f)
        }
        val roiColor = when {
            a.roiPct >= 1.5 -> p.positive
            a.roiPct > 0.0 -> p.warning
            else -> p.negative
        }
        val roiBg = when {
            a.roiPct >= 1.5 -> p.positiveSoft
            a.roiPct > 0.0 -> p.warningSoft
            else -> p.negativeSoft
        }
        val roiBadge = UiTheme.badge(
            context,
            String.format(java.util.Locale.US, "%.2f%%", a.roiPct),
            roiColor,
            roiBg,
            sizeSp = 10f
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, left = 5f)
        }
        timingRow.addView(buyBadge)
        timingRow.addView(sellBadge)
        timingRow.addView(roiBadge)

        timingRow.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        val maxProfitColor = if (a.limitReached) p.textMuted else if (a.maxProfit > 0L) p.positive else p.textMuted
        timingRow.addView(
            UiTheme.label(
                context,
                "${if (a.limitReached) "Cap: " else ""}${GeMath.formatSignedGp(a.maxProfit)}",
                12f,
                maxProfitColor,
                bold = true,
                tabular = true
            )
        )
        card.addView(timingRow)

        // Risk flags (only if present) — show most critical TA alerts first (max 3 pills to keep cards clean)
        val displayFlags = a.riskFlags.filter { it != RiskFlag.LIMIT_HIT && it != RiskFlag.UNVERIFIED }.take(3)
        if (displayFlags.isNotEmpty() || a.capitalRequired > controller.settings.capitalGp || (a.technical.hasDeepHistory && a.technical.verdict == com.smolkat.geflipper.core.TradeVerdict.STRONG_FLIP)) {
            val flagRow = UiTheme.row(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).margins(context, top = 6f)
            }
            if (a.technical.hasDeepHistory && a.technical.verdict == com.smolkat.geflipper.core.TradeVerdict.STRONG_FLIP && displayFlags.isEmpty()) {
                flagRow.addView(
                    UiTheme.badge(context, "✓ 30d Verified", p.positive, p.positiveSoft, sizeSp = 9.5f).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).margins(context, right = 5f)
                    }
                )
            }
            for (rf in displayFlags) {
                val (fc, fbg) = when (rf) {
                    RiskFlag.TAX_EXEMPT -> p.positive to p.positiveSoft
                    RiskFlag.SPIKE_HIGH, RiskFlag.FALLING, RiskFlag.WIDE_SPREAD -> p.negative to p.negativeSoft
                    RiskFlag.OVERBOUGHT, RiskFlag.ABNORMAL_SPREAD, RiskFlag.VOLATILE, RiskFlag.STALE, RiskFlag.LOW_VOL -> p.warning to p.warningSoft
                    RiskFlag.LIMIT_HIT, RiskFlag.UNVERIFIED -> p.textMuted to p.surfaceAlt
                }
                flagRow.addView(
                    UiTheme.badge(context, rf.label, fc, fbg, sizeSp = 9.5f).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).margins(context, right = 5f)
                    }
                )
            }
            if (a.capitalRequired > controller.settings.capitalGp && displayFlags.size < 3) {
                flagRow.addView(
                    UiTheme.badge(
                        context,
                        "Needs ${GeMath.formatCompact(a.capitalRequired)}",
                        p.warning,
                        p.warningSoft,
                        sizeSp = 9.5f
                    )
                )
            }
            card.addView(flagRow)
        }

        // Action row: 4h limit timer + Simulate button
        val actRow = UiTheme.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 8f)
        }
        val limitBtn = if (a.limitReached) {
            val tv = UiTheme.pillButton(
                context,
                "Limit: ${GeMath.formatCountdownMs(a.limitRemainingMs)}",
                p.warning,
                p.warningSoft,
                p.ripple,
                UiTheme.withAlpha(p.warning, 0x66),
                sizeSp = 11f,
                horizPadDp = 10f,
                vertPadDp = 5f
            ) {
                controller.clearLimit(a.item.id)
            }
            limitCountdownRefs[a.item.id] = tv
            tv
        } else {
            UiTheme.pillButton(
                context,
                "Mark Limit Hit",
                p.textSecondary,
                p.surfaceAlt,
                p.ripple,
                p.border,
                sizeSp = 11f,
                horizPadDp = 10f,
                vertPadDp = 5f
            ) {
                controller.markLimitHit(a.item.id, a.item.name)
            }
        }
        actRow.addView(limitBtn)

        if (a.item.isCustom) {
            actRow.addView(
                UiTheme.pillButton(
                    context,
                    "Remove",
                    p.negative,
                    p.negativeSoft,
                    p.ripple,
                    sizeSp = 11f,
                    horizPadDp = 9f,
                    vertPadDp = 5f
                ) {
                    controller.removeCustomItem(a.item.id)
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).margins(context, left = 6f)
                }
            )
        }

        actRow.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        actRow.addView(
            UiTheme.pillButton(
                context,
                if (activeSlot != null) "View Locked →" else "Simulate →",
                p.onAccent,
                if (activeSlot != null) p.warning else p.accent,
                p.ripple,
                sizeSp = 11f,
                horizPadDp = 12f,
                vertPadDp = 5f
            ) {
                onOpenSimulator(a.item.id)
            }
        )
        card.addView(actRow)

        return card
    }

    private fun metricCol(
        label: String,
        value: String,
        valueColor: Int,
        p: Palette,
        endAlign: Boolean = false
    ): LinearLayout {
        return UiTheme.col(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            gravity = if (endAlign) Gravity.END else Gravity.START
            addView(UiTheme.label(context, label, 8.5f, p.textMuted, bold = true, singleLine = true))
            addView(UiTheme.label(context, value, 12f, valueColor, bold = true, tabular = true, singleLine = true))
        }
    }

    private fun showSortDialog() {
        val options = SortOption.values()
        val labels = options.map { it.label }.toTypedArray()
        val currentIdx = options.indexOf(controller.filter.sortBy).coerceAtLeast(0)
        AlertDialog.Builder(context)
            .setTitle("Sort items by")
            .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                controller.updateFilter { it.copy(sortBy = options[which]) }
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun showAddItemDialog() {
        val container = UiTheme.col(context).apply {
            setPadding(UiTheme.dp(context, 18f), UiTheme.dp(context, 12f), UiTheme.dp(context, 18f), UiTheme.dp(context, 6f))
        }
        val queryInput = EditText(context).apply {
            hint = "Search any OSRS item (e.g. Twisted bow, Rune platebody)…"
            isSingleLine = true
        }
        container.addView(queryInput)

        val statusTv = UiTheme.label(context, "Loading Wiki item catalog…", 12f, palette.textMuted).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).margins(context, top = 8f, bottom = 6f)
        }
        container.addView(statusTv)

        val resultsScroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                UiTheme.dp(context, 280f)
            )
        }
        val resultsCol = UiTheme.col(context)
        resultsScroll.addView(resultsCol)
        container.addView(resultsScroll)

        val dialog = AlertDialog.Builder(context)
            .setTitle("Add OSRS Item")
            .setView(container)
            .setNegativeButton("Close", null)
            .create()

        var catalog: List<WikiMappingItem> = emptyList()

        fun populateResults(q: String) {
            resultsCol.removeAllViews()
            if (catalog.isEmpty()) return
            val needle = q.trim().lowercase()
            val matches = if (needle.isEmpty()) {
                catalog.take(30)
            } else {
                catalog.filter { it.name.lowercase().contains(needle) }.take(40)
            }
            statusTv.text = if (needle.isEmpty()) {
                "${catalog.size} tradeable items loaded. Type to search."
            } else {
                "Showing ${matches.size} match(es)"
            }
            for (m in matches) {
                val row = UiTheme.row(context).apply {
                    setPadding(UiTheme.dp(context, 8f), UiTheme.dp(context, 10f), UiTheme.dp(context, 8f), UiTheme.dp(context, 10f))
                    isClickable = true
                    setOnClickListener {
                        val added = controller.addCustomItem(m)
                        Toast.makeText(
                            context,
                            if (added) "Added ${m.name} — syncing price…" else "${m.name} already in list",
                            Toast.LENGTH_SHORT
                        ).show()
                        dialog.dismiss()
                    }
                }
                val info = UiTheme.col(context).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                info.addView(UiTheme.label(context, m.name, 13.5f, palette.textPrimary, bold = true))
                info.addView(
                    UiTheme.label(
                        context,
                        "ID ${m.id} • 4h limit ${GeMath.formatGp(m.limit.toLong())}${if (m.members) " • P2P" else " • F2P"}",
                        11f,
                        palette.textMuted
                    )
                )
                row.addView(info)
                row.addView(UiTheme.label(context, "+ Add", 12f, palette.accent, bold = true))
                resultsCol.addView(row)
                resultsCol.addView(UiTheme.divider(context, palette.border))
            }
        }

        queryInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                populateResults(s?.toString() ?: "")
            }
        })

        dialog.show()

        controller.loadWikiMapping { loaded, err ->
            if (err != null && loaded.isEmpty()) {
                statusTv.text = "Offline: $err"
            } else {
                catalog = loaded
                populateResults(queryInput.text?.toString() ?: "")
            }
        }
    }

    companion object {
        private const val PAGE_SIZE = 40
    }
}
