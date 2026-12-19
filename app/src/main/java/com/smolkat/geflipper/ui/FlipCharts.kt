package com.smolkat.geflipper.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.abs
import kotlin.math.max

/**
 * Horizontal proportional breakdown bar showing Buy Cost, GE Tax, and Net Profit (or Loss).
 */
class CostBreakdownBar(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    private var buyPart: Long = 100L
    private var taxPart: Long = 2L
    private var profitPart: Long = 5L
    private var buyColor: Int = 0xFF38BDF8.toInt()
    private var taxColor: Int = 0xFFF87171.toInt()
    private var profitColor: Int = 0xFF34D399.toInt()
    private var trackColor: Int = 0xFF1F2937.toInt()

    fun setData(
        buy: Long,
        tax: Long,
        profit: Long,
        buyCol: Int,
        taxCol: Int,
        profitCol: Int,
        trackCol: Int
    ) {
        buyPart = buy.coerceAtLeast(0L)
        taxPart = tax.coerceAtLeast(0L)
        profitPart = profit
        buyColor = buyCol
        taxColor = taxCol
        profitColor = profitCol
        trackColor = trackCol
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f

        paint.color = trackColor
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, paint)

        val absProfit = abs(profitPart)
        // Amplify tax & profit slices gently so thin margins stay visible on a phone screen
        val total = (buyPart + taxPart + absProfit).coerceAtLeast(1L).toFloat()
        var x = 0f

        val buyW = (buyPart.toFloat() / total) * w
        val rawTaxW = (taxPart.toFloat() / total) * w
        val rawProfitW = (absProfit.toFloat() / total) * w

        val minSlice = if (w > 40f) UiTheme.dpF(context, 6f) else 0f
        val taxW = if (taxPart > 0L) max(minSlice, rawTaxW) else 0f
        val profitW = if (absProfit > 0L) max(minSlice, rawProfitW) else 0f
        val adjBuyW = (w - taxW - profitW).coerceAtLeast(0f).coerceAtMost(buyW.coerceAtLeast(w * 0.35f))
        val used = adjBuyW + taxW + profitW
        val scale = if (used > 0f) w / used else 1f

        val seg1 = adjBuyW * scale
        val seg2 = taxW * scale
        val seg3 = profitW * scale

        canvas.save()
        val clipPath = android.graphics.Path().apply {
            addRoundRect(0f, 0f, w, h, r, r, android.graphics.Path.Direction.CW)
        }
        canvas.clipPath(clipPath)

        if (seg1 > 0f) {
            paint.color = buyColor
            canvas.drawRect(x, 0f, x + seg1, h, paint)
            x += seg1
        }
        if (seg2 > 0f) {
            paint.color = taxColor
            canvas.drawRect(x, 0f, x + seg2, h, paint)
            x += seg2
        }
        if (seg3 > 0f) {
            paint.color = profitColor
            canvas.drawRect(x, 0f, w, h, paint)
        }
        canvas.restore()
    }
}

/**
 * Split directional bar showing Buy-side (insta-sell ↓) vs Sell-side (insta-buy ↑) volume flow.
 */
class VolumeFlowBar(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var buyVol: Long = 1L
    private var sellVol: Long = 1L
    private var buyColor: Int = 0xFF38BDF8.toInt()
    private var sellColor: Int = 0xFFF59E0B.toInt()
    private var trackColor: Int = 0xFF1F2937.toInt()

    fun setData(buyVolume: Long, sellVolume: Long, buyCol: Int, sellCol: Int, trackCol: Int) {
        buyVol = buyVolume.coerceAtLeast(0L)
        sellVol = sellVolume.coerceAtLeast(0L)
        buyColor = buyCol
        sellColor = sellCol
        trackColor = trackCol
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f

        val clipPath = android.graphics.Path().apply {
            addRoundRect(0f, 0f, w, h, r, r, android.graphics.Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clipPath)

        val total = buyVol + sellVol
        if (total <= 0L) {
            paint.color = trackColor
            canvas.drawRect(0f, 0f, w, h, paint)
        } else {
            val buyW = (buyVol.toFloat() / total.toFloat()) * w
            val gap = UiTheme.dpF(context, 2f)
            paint.color = buyColor
            canvas.drawRect(0f, 0f, (buyW - gap / 2f).coerceAtLeast(0f), h, paint)
            paint.color = sellColor
            canvas.drawRect((buyW + gap / 2f).coerceAtMost(w), 0f, w, h, paint)
        }
        canvas.restore()
    }
}

/**
 * 3-segment capital allocation bar: Locked in GE Slots, Deployable Free, Reserve GP.
 */
class CapitalAllocBar(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var locked: Long = 0L
    private var freeDeployable: Long = 1L
    private var reserve: Long = 0L
    private var lockedColor: Int = 0xFFF59E0B.toInt()
    private var freeColor: Int = 0xFF34D399.toInt()
    private var reserveColor: Int = 0xFF38BDF8.toInt()
    private var trackColor: Int = 0xFF1F2937.toInt()

    fun setData(
        lockedGp: Long,
        freeGp: Long,
        reserveGp: Long,
        lockedCol: Int,
        freeCol: Int,
        reserveCol: Int,
        trackCol: Int
    ) {
        locked = lockedGp.coerceAtLeast(0L)
        freeDeployable = freeGp.coerceAtLeast(0L)
        reserve = reserveGp.coerceAtLeast(0L)
        lockedColor = lockedCol
        freeColor = freeCol
        reserveColor = reserveCol
        trackColor = trackCol
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f

        val clipPath = android.graphics.Path().apply {
            addRoundRect(0f, 0f, w, h, r, r, android.graphics.Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clipPath)

        val total = locked + freeDeployable + reserve
        if (total <= 0L) {
            paint.color = trackColor
            canvas.drawRect(0f, 0f, w, h, paint)
        } else {
            val lW = (locked.toFloat() / total.toFloat()) * w
            val fW = (freeDeployable.toFloat() / total.toFloat()) * w
            paint.color = lockedColor
            canvas.drawRect(0f, 0f, lW, h, paint)
            paint.color = freeColor
            canvas.drawRect(lW, 0f, lW + fW, h, paint)
            paint.color = reserveColor
            canvas.drawRect(lW + fW, 0f, w, h, paint)
        }
        canvas.restore()
    }
}

/**
 * Minimalist bar chart visualizing recent completed flip profits (supports negative losses).
 */
class ProfitBarChart(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = UiTheme.dpF(context, 1f).coerceAtLeast(1f)
    }
    private val rect = RectF()
    private var values: List<Long> = emptyList()
    private var posColor: Int = 0xFF34D399.toInt()
    private var negColor: Int = 0xFFF87171.toInt()
    private var axisColor: Int = 0xFF334155.toInt()

    fun setData(profits: List<Long>, positiveCol: Int, negativeCol: Int, axisCol: Int) {
        values = profits.takeLast(14)
        posColor = positiveCol
        negColor = negativeCol
        axisColor = axisCol
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padTop = UiTheme.dpF(context, 6f)
        val padBot = UiTheme.dpF(context, 6f)
        val usableH = (h - padTop - padBot).coerceAtLeast(1f)

        val hasNeg = values.any { it < 0L }
        val zeroY = if (hasNeg) padTop + usableH * 0.55f else h - padBot

        linePaint.color = axisColor
        canvas.drawLine(0f, zeroY, w, zeroY, linePaint)

        if (values.isEmpty()) return

        val maxAbs = values.maxOfOrNull { abs(it) }?.coerceAtLeast(1L)?.toFloat() ?: 1f
        val count = values.size
        val slotW = w / count.toFloat()
        val barW = (slotW * 0.62f).coerceAtMost(UiTheme.dpF(context, 22f))
        val corner = UiTheme.dpF(context, 4f)

        val maxPosH = (zeroY - padTop).coerceAtLeast(1f)
        val maxNegH = ((h - padBot) - zeroY).coerceAtLeast(1f)

        for (i in 0 until count) {
            val v = values[i]
            val cx = slotW * i + slotW / 2f
            val left = cx - barW / 2f
            val right = cx + barW / 2f

            if (v >= 0L) {
                val barH = max(UiTheme.dpF(context, 3f), (v.toFloat() / maxAbs) * maxPosH)
                paint.color = posColor
                rect.set(left, zeroY - barH, right, zeroY)
                canvas.drawRoundRect(rect, corner, corner, paint)
            } else {
                val barH = max(UiTheme.dpF(context, 3f), (abs(v).toFloat() / maxAbs) * maxNegH)
                paint.color = negColor
                rect.set(left, zeroY, right, zeroY + barH)
                canvas.drawRoundRect(rect, corner, corner, paint)
            }
        }
    }
}
