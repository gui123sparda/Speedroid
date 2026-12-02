package com.example.tunerstudioandroid.vss

/** Page 13 extension for the Speeduino v0.4 shield (mapping 3) on Mega 2560. */
object VssOutputDefinition {
    const val signature = "speeduino 202501-vssout"

    fun fromStock(stock: String): String {
        val reservedPins = setOf(24, 34, 38, 40)
        val pinOptions = (0..41).joinToString(", ") { pin ->
            when (pin) {
                in 22..41 -> if (pin in reservedPins) "\"INVALID\"" else "\"D$pin\""
                else -> "\"INVALID\""
            }
        }
        val enabledOptions = (0..165).joinToString(", ") { value ->
            when (value) {
                0 -> "\"Desligada\""
                165 -> "\"Ligada\""
                else -> "\"INVALID\""
            }
        }
        return stock
            .replace("\"speeduino 202501\"", "\"$signature\"")
            .replace(Regex("(?m)^ +unused12_106_115=.*$"), """
                vssOutputEnable = bits, U08, 106, [0:7], $enabledOptions
                vssOutputPin = bits, U08, 107, [0:7], $pinOptions
                vssOutputPpk = scalar, U16, 108, "pulsos/km", 1.0, 0.0, 1, 25500, 0
                unused12_110_115 = array, U08, 110, [6], "", 1.0, 0.0, 0, 255, 0
            """.trimIndent())
            .replace("requiresPowerCycle = vssPin", """
                requiresPowerCycle = vssPin
                requiresPowerCycle = vssOutputEnable
                requiresPowerCycle = vssOutputPin
                requiresPowerCycle = vssOutputPpk
            """.trimIndent())
            .replace("    dialog = tacho,", """
                dialog = vssOutput, "Saída VSS para velocímetro"
                    text = "Speeduino v0.4 com Mega 2560. Use um pino livre, grave na ECU e reinicie."
                    field = "Saída de pulsos", vssOutputEnable
                    field = "Pino de saída", vssOutputPin, { vssOutputEnable == 165 }
                    field = "Pulsos por quilômetro", vssOutputPpk, { vssOutputEnable == 165 }

                dialog = tacho,
            """.trimIndent())
    }
}
