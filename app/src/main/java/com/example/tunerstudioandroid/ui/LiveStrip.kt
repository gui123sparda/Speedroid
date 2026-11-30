package com.example.tunerstudioandroid.ui

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.tunerstudioandroid.AppPalette
import com.example.tunerstudioandroid.StudioSession
import java.util.Locale
import kotlin.math.absoluteValue

/** Compact, freshness-aware readout strip shared by map browsing and map editing. */
class LiveStrip(
    context: Context,
    private val session: StudioSession,
    private val palette: AppPalette
) : HorizontalScrollView(context) {
    private data class Channel(val label: String, val name: String, val unit: String, val transform: (Double) -> Double = { it })
    private data class Readout(val channel: Channel, val value: TextView)

    private val density = resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()
    private val source = TextView(context)
    private val freshness = TextView(context)
    private val readouts = mutableListOf<Readout>()
    private var lastUpdate = Long.MIN_VALUE

    init {
        isHorizontalScrollBarEnabled = false
        setBackgroundColor(palette.surface)
        val strip = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        source.apply {
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.secondary)
            setPadding(dp(8), dp(5), dp(8), dp(5))
            setBackgroundColor(palette.raised)
        }
        strip.addView(source, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(4) })

        listOf(
            Channel("RPM", "rpm", "rpm"),
            Channel("MAP", "map", "kPa"),
            Channel("TPS", "tps", "%"),
            Channel("AFR / λ", "afr", "AFR"),
            Channel("CLT", "coolantRaw", "°C") { it - 40.0 },
            Channel("Bateria", "batteryVoltage", "V")
        ).forEach { channel ->
            val cell = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), dp(3), dp(8), dp(3))
                minimumWidth = dp(68)
            }
            val label = TextView(context).apply {
                text = channel.label
                textSize = 10f
                setTextColor(palette.muted)
            }
            val value = TextView(context).apply {
                text = "—"
                textSize = 14f
                typeface = Typeface.MONOSPACE
                setTextColor(palette.text)
                maxLines = 1
            }
            cell.addView(label)
            cell.addView(value)
            strip.addView(cell, LinearLayout.LayoutParams(-2, -2))
            readouts += Readout(channel, value)
        }
        freshness.apply {
            textSize = 11f
            setTextColor(palette.muted)
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        strip.addView(freshness, LinearLayout.LayoutParams(-2, -2))
        addView(strip, LayoutParams(-2, -2))
        refresh(0L, force = true)
    }

    fun refresh(now: Long, force: Boolean = false) {
        if (!force && now - lastUpdate < 200L) return
        lastUpdate = now
        val fresh = session.fresh
        val demo = session.transport.isSimulator
        source.text = if (demo) "DEMONSTRAÇÃO" else "AO VIVO"
        freshness.text = if (fresh) "" else "Aguardando dados"
        readouts.forEach { readout ->
            val value = if (fresh) session.channel(readout.channel.name)?.let(readout.channel.transform) else null
            readout.value.text = value?.takeIf { it.isFinite() }?.let { "${format(it)} ${readout.channel.unit}" } ?: "—"
        }
    }

    private fun format(value: Double): String = when {
        value.absoluteValue >= 1000 -> String.format(Locale.getDefault(), "%.0f", value)
        value.absoluteValue >= 100 -> String.format(Locale.getDefault(), "%.1f", value)
        else -> String.format(Locale.getDefault(), "%.2f", value)
    }
}
