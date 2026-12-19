package com.smolkat.geflipper.ui

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.smolkat.geflipper.core.AccentPalette
import com.smolkat.geflipper.core.FillEase
import com.smolkat.geflipper.core.ThemeMode

data class Palette(
    val isLight: Boolean,
    val bg: Int,
    val surface: Int,
    val surfaceAlt: Int,
    val border: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textMuted: Int,
    val accent: Int,
    val onAccent: Int,
    val accentSoft: Int,
    val positive: Int,
    val positiveSoft: Int,
    val negative: Int,
    val negativeSoft: Int,
    val info: Int,
    val infoSoft: Int,
    val warning: Int,
    val warningSoft: Int,
    val ripple: Int
)

object UiTheme {
    fun resolve(context: Context, mode: ThemeMode, accent: AccentPalette): Palette {
        val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val effectiveMode = when (mode) {
            ThemeMode.SYSTEM -> if (systemDark) ThemeMode.DARK else ThemeMode.LIGHT
            else -> mode
        }

        val accentColor = accent.hex
        val onAccent = accent.onAccentHex

        return when (effectiveMode) {
            ThemeMode.LIGHT -> Palette(
                isLight = true,
                bg = 0xFFF1F5F9.toInt(),
                surface = 0xFFFFFFFF.toInt(),
                surfaceAlt = 0xFFE2E8F0.toInt(),
                border = 0xFFCBD5E1.toInt(),
                textPrimary = 0xFF0F172A.toInt(),
                textSecondary = 0xFF334155.toInt(),
                textMuted = 0xFF64748B.toInt(),
                accent = accentColor,
                onAccent = onAccent,
                accentSoft = withAlpha(accentColor, 0x24),
                positive = 0xFF059669.toInt(),
                positiveSoft = 0xFFD1FAE5.toInt(),
                negative = 0xFFDC2626.toInt(),
                negativeSoft = 0xFFFEE2E2.toInt(),
                info = 0xFF0284C7.toInt(),
                infoSoft = 0xFFE0F2FE.toInt(),
                warning = 0xFFD97706.toInt(),
                warningSoft = 0xFFFEF3C7.toInt(),
                ripple = 0x1A0F172A
            )
            ThemeMode.AMOLED -> Palette(
                isLight = false,
                bg = 0xFF000000.toInt(),
                surface = 0xFF0D1117.toInt(),
                surfaceAlt = 0xFF161B22.toInt(),
                border = 0xFF21262D.toInt(),
                textPrimary = 0xFFF1F5F9.toInt(),
                textSecondary = 0xFFCBD5E1.toInt(),
                textMuted = 0xFF8B949E.toInt(),
                accent = accentColor,
                onAccent = onAccent,
                accentSoft = withAlpha(accentColor, 0x2E),
                positive = 0xFF34D399.toInt(),
                positiveSoft = 0xFF063226.toInt(),
                negative = 0xFFF87171.toInt(),
                negativeSoft = 0xFF3B1218.toInt(),
                info = 0xFF38BDF8.toInt(),
                infoSoft = 0xFF0B2942.toInt(),
                warning = 0xFFFBBF24.toInt(),
                warningSoft = 0xFF3B2806.toInt(),
                ripple = 0x26FFFFFF
            )
            else -> Palette(
                isLight = false,
                bg = 0xFF0F141C.toInt(),
                surface = 0xFF18202C.toInt(),
                surfaceAlt = 0xFF111827.toInt(),
                border = 0xFF283548.toInt(),
                textPrimary = 0xFFF1F5F9.toInt(),
                textSecondary = 0xFFCBD5E1.toInt(),
                textMuted = 0xFF94A3B8.toInt(),
                accent = accentColor,
                onAccent = onAccent,
                accentSoft = withAlpha(accentColor, 0x2E),
                positive = 0xFF34D399.toInt(),
                positiveSoft = 0xFF0A2E25.toInt(),
                negative = 0xFFF87171.toInt(),
                negativeSoft = 0xFF38161E.toInt(),
                info = 0xFF38BDF8.toInt(),
                infoSoft = 0xFF0E293D.toInt(),
                warning = 0xFFFBBF24.toInt(),
                warningSoft = 0xFF35260A.toInt(),
                ripple = 0x22FFFFFF
            )
        }
    }

    fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }

    fun easeColor(p: Palette, ease: FillEase): Int = when (ease) {
        FillEase.VERY_EASY -> p.positive
        FillEase.EASY -> p.info
        FillEase.MODERATE -> p.warning
        FillEase.SLOW -> 0xFFFB923C.toInt()
        FillEase.HARD, FillEase.VERY_SLOW -> p.negative
    }

    fun easeBg(p: Palette, ease: FillEase): Int = when (ease) {
        FillEase.VERY_EASY -> p.positiveSoft
        FillEase.EASY -> p.infoSoft
        FillEase.MODERATE -> p.warningSoft
        FillEase.SLOW -> withAlpha(0xFFFB923C.toInt(), 0x2E)
        FillEase.HARD, FillEase.VERY_SLOW -> p.negativeSoft
    }

    fun dp(context: Context, value: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            context.resources.displayMetrics
        ).toInt()
    }

    fun dpF(context: Context, value: Float): Float {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            context.resources.displayMetrics
        )
    }

    fun roundedBg(
        context: Context,
        fill: Int,
        radiusDp: Float = 14f,
        strokeColor: Int? = null,
        strokeDp: Float = 1f
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(context, radiusDp)
            setColor(fill)
            if (strokeColor != null) {
                setStroke(dp(context, strokeDp).coerceAtLeast(1), strokeColor)
            }
        }
    }

    fun rippleBg(
        context: Context,
        fill: Int,
        rippleColor: Int,
        radiusDp: Float = 14f,
        strokeColor: Int? = null,
        strokeDp: Float = 1f
    ): RippleDrawable {
        val content = roundedBg(context, fill, radiusDp, strokeColor, strokeDp)
        val mask = roundedBg(context, 0xFFFFFFFF.toInt(), radiusDp)
        return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
    }

    fun circleRipple(context: Context, fill: Int, rippleColor: Int): RippleDrawable {
        val content = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fill)
        }
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xFFFFFFFF.toInt())
        }
        return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
    }

    fun label(
        context: Context,
        text: String,
        sizeSp: Float,
        color: Int,
        bold: Boolean = false,
        tabular: Boolean = false,
        singleLine: Boolean = false
    ): TextView {
        return TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            if (tabular) fontFeatureSettings = "tnum"
            if (singleLine) maxLines = 1
        }
    }

    fun badge(
        context: Context,
        text: String,
        textColor: Int,
        bgColor: Int,
        strokeColor: Int? = null,
        sizeSp: Float = 10.5f,
        tabular: Boolean = true
    ): TextView {
        return label(context, text, sizeSp, textColor, bold = true, tabular = tabular, singleLine = true).apply {
            background = roundedBg(context, bgColor, 8f, strokeColor, 0.75f)
            setPadding(dp(context, 7f), dp(context, 2.5f), dp(context, 7f), dp(context, 2.5f))
            gravity = Gravity.CENTER
        }
    }

    fun pillButton(
        context: Context,
        text: String,
        textColor: Int,
        bgColor: Int,
        rippleColor: Int,
        strokeColor: Int? = null,
        sizeSp: Float = 12f,
        horizPadDp: Float = 12f,
        vertPadDp: Float = 7f,
        onClick: () -> Unit
    ): TextView {
        return label(context, text, sizeSp, textColor, bold = true, singleLine = true).apply {
            background = rippleBg(context, bgColor, rippleColor, 10f, strokeColor, 1f)
            setPadding(dp(context, horizPadDp), dp(context, vertPadDp), dp(context, horizPadDp), dp(context, vertPadDp))
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            attachPressScale(this)
            setOnClickListener { onClick() }
        }
    }

    fun iconCircleButton(
        context: Context,
        iconRes: Int,
        iconTint: Int,
        bgColor: Int,
        rippleColor: Int,
        sizeDp: Float = 38f,
        onClick: () -> Unit
    ): ImageView {
        val sz = dp(context, sizeDp)
        val pad = dp(context, sizeDp * 0.24f)
        return ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(sz, sz)
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(iconTint)
            setPadding(pad, pad, pad, pad)
            background = circleRipple(context, bgColor, rippleColor)
            isClickable = true
            isFocusable = true
            attachPressScale(this)
            setOnClickListener { onClick() }
        }
    }

    fun divider(context: Context, color: Int): View {
        return View(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(context, 1f).coerceAtLeast(1)
            )
            setBackgroundColor(color)
        }
    }

    fun attachPressScale(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(80L).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(110L).start()
            }
            false
        }
    }

    fun row(context: Context, gravity: Int = Gravity.CENTER_VERTICAL): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            this.gravity = gravity
        }
    }

    fun col(context: Context): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
    }

    fun lpMatchWrap(
        topDp: Float = 0f,
        bottomDp: Float = 0f,
        leftDp: Float = 0f,
        rightDp: Float = 0f
    ): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            // Note: callers should use applyMargins when dp conversion is needed
        }
    }

    fun LinearLayout.LayoutParams.margins(
        context: Context,
        left: Float = 0f,
        top: Float = 0f,
        right: Float = 0f,
        bottom: Float = 0f
    ): LinearLayout.LayoutParams {
        setMargins(dp(context, left), dp(context, top), dp(context, right), dp(context, bottom))
        return this
    }
}
