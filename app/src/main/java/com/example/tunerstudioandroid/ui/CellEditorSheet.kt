package com.example.tunerstudioandroid.ui

import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import com.example.tunerstudioandroid.AppPalette
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.util.Locale

/** Numeric editor for one map point or a selected group of points. */
class CellEditorSheet(
    private val context: Context,
    private val palette: AppPalette,
    private val title: String,
    private val initialValue: Double,
    private val units: String,
    private val low: Double?,
    private val high: Double?,
    private val selectionSize: Int,
    private val onApply: (Double, Boolean) -> Unit
) {
    private val dp = { value: Int -> SpeedroidDesign.dp(context, value) }

    fun show() {
        val dialog = BottomSheetDialog(context)
        val page = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(24))
        }
        page.addView(SpeedroidDesign.section(context, title, 20f, palette.text))
        if (units.isNotBlank()) page.addView(SpeedroidDesign.text(context, units, 14f, palette.muted, 0, 8))
        if (low != null && high != null) page.addView(SpeedroidDesign.text(
            context,
            "Faixa do INI: ${fmt(low)} a ${fmt(high)}${if (units.isBlank()) "" else " $units"}",
            13f,
            palette.muted,
            0,
            8
        ))

        val input = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            textSize = 24f
            typeface = android.graphics.Typeface.MONOSPACE
            setText(fmt(initialValue))
            selectAll()
            contentDescription = "Novo valor"
        }
        page.addView(input, LinearLayout.LayoutParams(-1, dp(64)))
        val preview = SpeedroidDesign.text(context, "${fmt(initialValue)} → ${fmt(initialValue)}", 14f, palette.muted, 0, 8)
        page.addView(preview)
        val stepRow = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
        }
        page.addView(stepRow, LinearLayout.LayoutParams(-1, -2))
        fun adjust(amount: Double) {
            val current = input.text.toString().replace(',', '.').toDoubleOrNull() ?: initialValue
            input.setText(fmt(current + amount))
            input.setSelection(input.text.length)
        }
        listOf("−10" to -10.0, "−0,1" to -.1, "+0,1" to .1, "+10" to 10.0).forEach { (label, amount) ->
            stepRow.addView(SpeedroidDesign.button(context, label, palette, SpeedroidDesign.ButtonStyle.OUTLINE) {
                adjust(amount)
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val parsed = s?.toString()?.replace(',', '.')?.toDoubleOrNull()
                preview.text = if (parsed == null) "Valor inválido" else
                    "${fmt(initialValue)} → ${fmt(parsed)}${if (units.isBlank()) "" else " $units"}"
            }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        val actions = LinearLayout(context).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }
        page.addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        actions.addView(SpeedroidDesign.button(context, "Cancelar", palette, SpeedroidDesign.ButtonStyle.TEXT) {
            dialog.dismiss()
        })
        fun apply(selection: Boolean) {
            val value = input.text.toString().replace(',', '.').toDoubleOrNull()
            when {
                value == null || !value.isFinite() -> input.error = "Informe um valor válido"
                low != null && high != null && value !in low..high -> input.error = "Valor fora da faixa do INI"
                else -> {
                    onApply(value, selection)
                    dialog.dismiss()
                }
            }
        }
        if (selectionSize > 1) actions.addView(SpeedroidDesign.button(
            context, "Aplicar à seleção ($selectionSize)", palette, SpeedroidDesign.ButtonStyle.OUTLINE
        ) { apply(true) })
        actions.addView(SpeedroidDesign.button(context, "Aplicar", palette, SpeedroidDesign.ButtonStyle.FILLED) {
            apply(false)
        })
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            descendantFocusability = ScrollView.FOCUS_AFTER_DESCENDANTS
            addView(page)
        }
        dialog.setContentView(scroll)
        dialog.behavior.maxHeight = (context.resources.displayMetrics.heightPixels * .9f).toInt()
        dialog.show()
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
    }

    private fun fmt(value: Double) = String.format(Locale.getDefault(), "%.2f", value)
}
