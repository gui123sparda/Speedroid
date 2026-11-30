package com.example.tunerstudioandroid.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import com.example.tunerstudioandroid.AppPalette
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.android.material.snackbar.Snackbar
import androidx.coordinatorlayout.widget.CoordinatorLayout

/** Shared factories and dimensions for the programmatic Speedroid View UI. */
object SpeedroidDesign {
    object Space {
        const val TINY = 2
        const val SMALL = 4
        const val MEDIUM = 8
        const val LARGE = 12
        const val SECTION = 16
        const val PAGE = 24
    }

    object Radius {
        const val CONTROL = 8
        const val CARD = 14
    }

    enum class ButtonStyle { FILLED, TONAL, OUTLINE, TEXT }

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun text(
        context: Context,
        value: CharSequence,
        sizeSp: Float,
        color: Int,
        horizontalPaddingDp: Int = 4,
        verticalPaddingDp: Int = 6
    ) = TextView(context).apply {
        text = value
        textSize = sizeSp
        setTextColor(color)
        setPadding(
            dp(context, horizontalPaddingDp), dp(context, verticalPaddingDp),
            dp(context, horizontalPaddingDp), dp(context, verticalPaddingDp)
        )
    }

    fun section(context: Context, title: String, sizeSp: Float, color: Int) =
        text(context, title, sizeSp, color, horizontalPaddingDp = 0, verticalPaddingDp = 0).apply {
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            ViewCompat.setAccessibilityHeading(this, true)
            setPadding(0, dp(context, Space.LARGE), 0, dp(context, Space.SMALL + 2))
        }

    fun card(
        context: Context,
        parent: ViewGroup,
        palette: AppPalette,
        radiusDp: Int = Radius.CARD,
        horizontalPaddingDp: Int = Space.LARGE,
        verticalPaddingDp: Int = Space.MEDIUM + 2
    ) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = shape(context, palette.surface, palette.border, radiusDp)
        setPadding(
            dp(context, horizontalPaddingDp), dp(context, verticalPaddingDp),
            dp(context, horizontalPaddingDp), dp(context, verticalPaddingDp)
        )
        parent.addView(this, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(0, dp(context, Space.SMALL + 2), 0, dp(context, Space.SMALL + 2))
        })
    }

    fun button(
        context: Context,
        label: CharSequence,
        palette: AppPalette,
        style: ButtonStyle,
        action: () -> Unit
    ) = MaterialButton(context).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        minHeight = dp(context, 48)
        insetTop = 0
        insetBottom = 0
        setPadding(dp(context, Space.LARGE), dp(context, Space.MEDIUM), dp(context, Space.LARGE), dp(context, Space.MEDIUM))
        cornerRadius = dp(context, Radius.CONTROL)
        val backgroundColor = when (style) {
            ButtonStyle.FILLED -> palette.secondary
            ButtonStyle.TONAL -> palette.raised
            ButtonStyle.OUTLINE, ButtonStyle.TEXT -> Color.TRANSPARENT
        }
        val foregroundColor = when (style) {
            ButtonStyle.FILLED -> palette.background
            ButtonStyle.TONAL, ButtonStyle.OUTLINE, ButtonStyle.TEXT -> palette.accent
        }
        backgroundTintList = ColorStateList.valueOf(backgroundColor)
        setTextColor(foregroundColor)
        strokeWidth = if (style == ButtonStyle.OUTLINE || style == ButtonStyle.TONAL) dp(context, 1) else 0
        strokeColor = ColorStateList.valueOf(if (style == ButtonStyle.TEXT) Color.TRANSPARENT else palette.border)
        rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.text, 36))
        gravity = Gravity.CENTER
        setOnClickListener { action() }
    }

    fun searchField(
        context: Context,
        label: String,
        value: String,
        palette: AppPalette
    ) = TextInputLayout(context).apply {
        hint = label
        isHintEnabled = true
        boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
        boxStrokeColor = palette.border
        setBoxCornerRadii(
            dp(context, Radius.CONTROL).toFloat(), dp(context, Radius.CONTROL).toFloat(),
            dp(context, Radius.CONTROL).toFloat(), dp(context, Radius.CONTROL).toFloat()
        )
        val input = TextInputEditText(context).apply {
            hint = label
            setSingleLine()
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            minHeight = dp(context, 52)
            setText(value)
            setPadding(dp(context, Space.LARGE), dp(context, Space.MEDIUM), dp(context, Space.LARGE), dp(context, Space.MEDIUM))
        }
        addView(input, LinearLayout.LayoutParams(-1, -2))
    }

    fun snackbarHost(context: Context, content: View) = CoordinatorLayout(context).apply {
        addView(content, CoordinatorLayout.LayoutParams(-1, -1))
    }

    fun showSnackbar(host: View, message: CharSequence, duration: Int = Snackbar.LENGTH_LONG) {
        Snackbar.make(host, message, duration).show()
    }

    fun shape(context: Context, color: Int, strokeColor: Int? = null, radiusDp: Int = Radius.CARD) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(context, radiusDp).toFloat()
            strokeColor?.let { setStroke(dp(context, 1), it) }
        }

    fun ripple(context: Context, palette: AppPalette, color: Int, border: Boolean = false, radiusDp: Int = Radius.CARD) =
        RippleDrawable(
            ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.text, 36)),
            shape(context, color, palette.border.takeIf { border }, radiusDp),
            shape(context, Color.WHITE, radiusDp = radiusDp)
        )
}
