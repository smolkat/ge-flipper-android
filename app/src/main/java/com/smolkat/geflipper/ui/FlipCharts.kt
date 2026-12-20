package com.smolkat.geflipper.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import com.smolkat.geflipper.core.GeMath
import com.smolkat.geflipper.core.PricePoint
import com.smolkat.geflipper.core.TechnicalAnalysis
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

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

/**
 * Interactive-style multi-timeframe (7d / 30d / 90d) price history Canvas chart featuring:
 * - High/Low range ribbon
 * - Volume mini-histogram at the bottom
 * - Midpoint line & Moving Average overlay
 * - Dashed median baseline + current live price marker
 * - Red spike anomaly dots (Modified Z-Score >= 2.4)
 */
class PriceHistoryChart(context: Context) : View(context) {
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = UiTheme.dpF(context, 2f)
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val maPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = UiTheme.dpF(context, 1.4f)
        strokeJoin = Paint.Join.ROUND
    }
    private val medPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = UiTheme.dpF(context, 1f)
        pathEffect = DashPathEffect(floatArrayOf(UiTheme.dpF(context, 5f), UiTheme.dpF(context, 4f)), 0f)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = UiTheme.dpF(context, 9.5f)
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pathMid = Path()
    private val pathMa = Path()
    private val pathBand = Path()

    private var points: List<PricePoint> = emptyList()
    private var spikeIndices: Set<Int> = emptySet()
    private var currentPrice: Long = 0L
    private var medianLine: Double? = null
    private var pLineCol = 0xFF38BDF8.toInt()
    private var pMaCol = 0xFFF59E0B.toInt()
    private var pSpikeCol = 0xFFF87171.toInt()
    private var pVolCol = 0xFF334155.toInt()
    private var pTextCol = 0xFF94A3B8.toInt()
    private var pGridCol = 0xFF283548.toInt()
    private var pLiveCol = 0xFF34D399.toInt()

    fun setData(
        pts: List<PricePoint>,
        liveMid: Long,
        median: Double?,
        lineCol: Int,
        maCol: Int,
        spikeCol: Int,
        volCol: Int,
        textCol: Int,
        gridCol: Int,
        liveCol: Int
    ) {
        points = pts
        spikeIndices = TechnicalAnalysis.detectChartSpikes(pts)
        currentPrice = liveMid
        medianLine = median
        pLineCol = lineCol
        pMaCol = maCol
        pSpikeCol = spikeCol
        pVolCol = volCol
        pTextCol = textCol
        pGridCol = gridCol
        pLiveCol = liveCol
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        textPaint.color = pTextCol
        val valid = points.filter { it.midpoint != null }
        if (valid.size < 2) {
            textPaint.textAlign = Paint.Align.CENTER
            canvas.drawText("No historical candles loaded yet", w / 2f, h / 2f, textPaint)
            textPaint.textAlign = Paint.Align.LEFT
            return
        }

        val padLeft = UiTheme.dpF(context, 4f)
        val padRight = UiTheme.dpF(context, 46f)
        val padTop = UiTheme.dpF(context, 10f)
        val padBot = UiTheme.dpF(context, 18f)
        val chartW = (w - padLeft - padRight).coerceAtLeast(10f)
        val chartH = (h - padTop - padBot).coerceAtLeast(10f)
        val bottomY = padTop + chartH

        var minP = Double.MAX_VALUE
        var maxP = 0.0
        var maxVol = 1L
        for (pt in points) {
            val lo = (pt.avgLow ?: pt.midpoint?.toLong() ?: continue).toDouble()
            val hi = (pt.avgHigh ?: pt.midpoint?.toLong() ?: continue).toDouble()
            if (lo > 0.0 && lo < minP) minP = lo
            if (hi > maxP) maxP = hi
            if (pt.totalVolume > maxVol) maxVol = pt.totalVolume
        }
        if (currentPrice > 0L) {
            minP = min(minP, currentPrice.toDouble())
            maxP = max(maxP, currentPrice.toDouble())
        }
        if (medianLine != null && medianLine!! > 0.0) {
            minP = min(minP, medianLine!!)
            maxP = max(maxP, medianLine!!)
        }
        if (minP == Double.MAX_VALUE) return
        val span = (maxP - minP).coerceAtLeast(max(1.0, maxP * 0.02))
        val yMin = (minP - span * 0.08).coerceAtLeast(0.0)
        val yMax = maxP + span * 0.08
        val ySpan = (yMax - yMin).coerceAtLeast(1.0)

        fun mapX(i: Int): Float {
            if (points.size <= 1) return padLeft
            return padLeft + (i.toFloat() / (points.size - 1).toFloat()) * chartW
        }
        fun mapY(price: Double): Float {
            return (bottomY - ((price - yMin) / ySpan).toFloat() * chartH).coerceIn(padTop, bottomY)
        }

        // Gridlines + right-side price labels
        medPaint.color = pGridCol
        textPaint.textAlign = Paint.Align.LEFT
        val gridLevels = listOf(yMax - ySpan * 0.05, (yMin + yMax) / 2.0, yMin + ySpan * 0.05)
        for (lvl in gridLevels) {
            val y = mapY(lvl)
            canvas.drawLine(padLeft, y, padLeft + chartW, y, medPaint)
            canvas.drawText(GeMath.formatCompact(lvl.toLong()), padLeft + chartW + UiTheme.dpF(context, 4f), y + UiTheme.dpF(context, 3f), textPaint)
        }

        // Subtle volume histogram along bottom 20%
        fillPaint.color = UiTheme.withAlpha(pVolCol, 0x88)
        val volMaxH = chartH * 0.22f
        val barW = max(1.5f, (chartW / points.size.toFloat()) * 0.72f)
        for (i in points.indices) {
            val v = points[i].totalVolume
            if (v <= 0L) continue
            val vh = (v.toFloat() / maxVol.toFloat()) * volMaxH
            val cx = mapX(i)
            canvas.drawRect(cx - barW / 2f, bottomY - vh, cx + barW / 2f, bottomY, fillPaint)
        }

        // Dashed median baseline
        medianLine?.let { med ->
            if (med > 0.0) {
                medPaint.color = UiTheme.withAlpha(pMaCol, 0xAA)
                val my = mapY(med)
                canvas.drawLine(padLeft, my, padLeft + chartW, my, medPaint)
            }
        }

        // High-Low shaded band
        pathBand.reset()
        val bandXs = ArrayList<Float>(points.size)
        val bandHiYs = ArrayList<Float>(points.size)
        val bandLoYs = ArrayList<Float>(points.size)
        for (i in points.indices) {
            val pt = points[i]
            val mid = pt.midpoint ?: continue
            val hi = (pt.avgHigh?.toDouble() ?: mid)
            val lo = (pt.avgLow?.toDouble() ?: mid)
            bandXs.add(mapX(i))
            bandHiYs.add(mapY(hi))
            bandLoYs.add(mapY(lo))
        }
        if (bandXs.size >= 2) {
            pathBand.moveTo(bandXs[0], bandHiYs[0])
            for (i in 1 until bandXs.size) pathBand.lineTo(bandXs[i], bandHiYs[i])
            for (i in bandXs.lastIndex downTo 0) pathBand.lineTo(bandXs[i], bandLoYs[i])
            pathBand.close()
            fillPaint.color = UiTheme.withAlpha(pLineCol, 0x26)
            canvas.drawPath(pathBand, fillPaint)
        }

        // Moving average curve (window ~12% of visible candles)
        val maWin = (points.size / 8).coerceIn(5, 20)
        pathMa.reset()
        var maStarted = false
        val windowBuf = ArrayDeque<Double>(maWin)
        for (i in points.indices) {
            val mid = points[i].midpoint ?: continue
            windowBuf.addLast(mid)
            if (windowBuf.size > maWin) windowBuf.removeFirst()
            if (windowBuf.size >= 3) {
                val mx = mapX(i)
                val my = mapY(windowBuf.average())
                if (!maStarted) {
                    pathMa.moveTo(mx, my)
                    maStarted = true
                } else {
                    pathMa.lineTo(mx, my)
                }
            }
        }
        maPaint.color = UiTheme.withAlpha(pMaCol, 0xCC)
        canvas.drawPath(pathMa, maPaint)

        // Midpoint price line
        pathMid.reset()
        var started = false
        for (i in points.indices) {
            val mid = points[i].midpoint ?: continue
            val x = mapX(i)
            val y = mapY(mid)
            if (!started) {
                pathMid.moveTo(x, y)
                started = true
            } else {
                pathMid.lineTo(x, y)
            }
        }
        linePaint.color = pLineCol
        canvas.drawPath(pathMid, linePaint)

        // Highlight spike anomaly dots (Modified Z-Score >= 2.4)
        val spikeR = UiTheme.dpF(context, 3f)
        dotPaint.color = pSpikeCol
        for (idx in spikeIndices) {
            val mid = points.getOrNull(idx)?.midpoint ?: continue
            canvas.drawCircle(mapX(idx), mapY(mid), spikeR, dotPaint)
        }

        // Live current price marker on right edge
        if (currentPrice > 0L) {
            val ly = mapY(currentPrice.toDouble())
            medPaint.color = UiTheme.withAlpha(pLiveCol, 0xBB)
            canvas.drawLine(padLeft, ly, padLeft + chartW, ly, medPaint)
            dotPaint.color = pLiveCol
            canvas.drawCircle(padLeft + chartW, ly, UiTheme.dpF(context, 3.8f), dotPaint)
        }

        // Footer legend
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.color = pTextCol
        val spikeNote = if (spikeIndices.isNotEmpty()) "  •  ● ${spikeIndices.size} spike${if (spikeIndices.size > 1) "s" else ""}" else ""
        canvas.drawText("— Price   — MA   -- Median$spikeNote", padLeft, h - UiTheme.dpF(context, 4f), textPaint)
    }
}
