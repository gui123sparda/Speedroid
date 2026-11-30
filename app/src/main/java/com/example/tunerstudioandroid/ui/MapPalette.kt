package com.example.tunerstudioandroid.ui

import androidx.core.graphics.ColorUtils
import com.example.tunerstudioandroid.AppPalette
import java.util.Locale

/** Value scales for map families, using the active app palette as their base. */
object MapPalette {
    enum class Family { FUEL, IGNITION, AFR, BOOST, GENERAL }

    fun family(name: String): Family {
        val key = name.lowercase(Locale.ROOT)
        return when {
            listOf("afr", "lambda", "o2").any(key::contains) -> Family.AFR
            listOf("boost", "map", "pressure").any(key::contains) -> Family.BOOST
            listOf("spark", "ign", "advance", "timing").any(key::contains) -> Family.IGNITION
            listOf("fuel", "ve", "fueling", "duty").any(key::contains) -> Family.FUEL
            else -> Family.GENERAL
        }
    }

    fun color(value: Double, low: Double, high: Double, name: String, palette: AppPalette): Int {
        val ratio = if (value.isFinite() && low.isFinite() && high.isFinite() && high > low) {
            ((value - low) / (high - low)).coerceIn(0.0, 1.0).toFloat()
        } else .5f
        val neutral = ColorUtils.blendARGB(palette.surface, palette.raised, .5f)
        val color = when (family(name)) {
            Family.FUEL -> if (ratio < .5f) ColorUtils.blendARGB(palette.critical, neutral, ratio * 2f)
                else ColorUtils.blendARGB(neutral, palette.secondary, (ratio - .5f) * 2f)
            Family.IGNITION -> if (ratio < .5f) ColorUtils.blendARGB(palette.secondary, palette.warning, ratio * 2f)
                else ColorUtils.blendARGB(palette.warning, palette.critical, (ratio - .5f) * 2f)
            Family.AFR -> {
                val green = ColorUtils.blendARGB(palette.secondary, 0xFF36A878.toInt(), .55f)
                if (ratio < .5f) ColorUtils.blendARGB(palette.critical, green, ratio * 2f)
                else ColorUtils.blendARGB(green, palette.secondary, (ratio - .5f) * 2f)
            }
            Family.BOOST -> if (ratio < .5f) ColorUtils.blendARGB(palette.secondary, neutral, ratio * 2f)
                else ColorUtils.blendARGB(neutral, palette.accent, (ratio - .5f) * 2f)
            Family.GENERAL -> if (ratio < .5f) ColorUtils.blendARGB(palette.secondary, neutral, ratio * 2f)
                else ColorUtils.blendARGB(neutral, palette.accent, (ratio - .5f) * 2f)
        }
        // ColorUtils.calculateContrast requires an opaque background; blending can round alpha to 254.
        return ColorUtils.setAlphaComponent(color, 255)
    }

    fun legend(low: Double, high: Double, units: String): String {
        val suffix = units.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
        return "${"%.2f".format(Locale.getDefault(), low)}$suffix  →  ${"%.2f".format(Locale.getDefault(), high)}$suffix"
    }
}
