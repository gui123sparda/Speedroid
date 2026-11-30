package com.example.tunerstudioandroid.ui

import android.content.Context
import android.view.Gravity
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.example.tunerstudioandroid.AppPalette
import com.example.tunerstudioandroid.StudioSession
import com.google.android.material.bottomsheet.BottomSheetDialog

class BurnSheet(
    private val context: Context,
    private val session: StudioSession,
    private val palette: AppPalette,
    private val onBurn: (onVerified: () -> Unit) -> Unit
) {
    private val dialog = BottomSheetDialog(context)
    private val dp = { value: Int -> SpeedroidDesign.dp(context, value) }
    private lateinit var pages: TextView
    private lateinit var signature: TextView
    private lateinit var message: TextView
    private lateinit var motorOff: CheckBox
    private lateinit var progress: ProgressBar
    private lateinit var burnButton: com.google.android.material.button.MaterialButton

    fun show() {
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(20))
        }
        body.addView(SpeedroidDesign.text(context, "Gravar na ECU", 20f, palette.text, 0, 8).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        body.addView(SpeedroidDesign.text(
            context,
            "As páginas só serão marcadas como gravadas depois da confirmação de leitura e da resposta de burn da ECU.",
            14f,
            palette.muted,
            0,
            8
        ))
        pages = SpeedroidDesign.text(context, "", 14f, palette.text, 0, 4)
        body.addView(pages)
        signature = SpeedroidDesign.text(context, "", 13f, palette.muted, 0, 4)
        body.addView(signature)
        motorOff = CheckBox(context).apply {
            text = "Motor desligado"
            setTextColor(palette.text)
            minHeight = dp(48)
        }
        body.addView(motorOff)
        message = SpeedroidDesign.text(context, "", 13f, palette.muted, 0, 4)
        body.addView(message)
        progress = ProgressBar(context).apply { isIndeterminate = true }
        body.addView(progress, LinearLayout.LayoutParams(dp(36), dp(36)).apply { gravity = Gravity.CENTER })
        burnButton = SpeedroidDesign.button(
            context,
            "Gravar páginas pendentes",
            palette,
            SpeedroidDesign.ButtonStyle.OUTLINE
        ) {
            if (canBurn()) onBurn { dialog.dismiss() }
        }.apply {
            setTextColor(palette.muted)
            contentDescription = "Gravar páginas pendentes com readback e confirmação"
        }
        body.addView(burnButton, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(SpeedroidDesign.Space.SMALL)
        })
        motorOff.setOnCheckedChangeListener { _, _ -> refresh() }
        dialog.setContentView(ScrollView(context).apply { addView(body) })
        refresh()
        dialog.setOnShowListener { refresh() }
        dialog.show()
    }

    fun refresh() {
        if (!::pages.isInitialized || dialog.isShowing.not()) return
        val dirtyPages = session.ecu.dirtyPages().filter { it >= 0 }.sorted()
        pages.text = if (dirtyPages.isEmpty()) "Nenhuma página pendente." else
            "Páginas: ${dirtyPages.joinToString { (it + 1).toString() }}"
        val actualSignature = session.transport.signature().orEmpty()
        val signatureMatches = actualSignature.equals(session.ini.signature, ignoreCase = true)
        signature.text = "Definição ${session.ini.signature} · ECU ${actualSignature.ifBlank { "sem assinatura" }}"
        val active = session.transport.isConnected
        val demo = session.transport.isSimulator
        val fresh = session.fresh
        val busy = session.busy
        val reason = when {
            busy -> "Operação em andamento…"
            session.error?.contains("failed during", ignoreCase = true) == true ->
                "Falha na verificação. Alterações restantes continuam pendentes. ${session.error}"
            demo -> "A demonstração não permite gravar na ECU."
            !active -> "Conecte a ECU para continuar."
            !signatureMatches -> "A assinatura do firmware não corresponde ao INI carregado."
            !fresh -> "Aguardando telemetria recente da ECU."
            dirtyPages.isEmpty() -> "Não há alterações pendentes."
            !motorOff.isChecked -> "Confirme que o motor está desligado."
            else -> ""
        }
        message.text = reason
        progress.visibility = if (busy) android.view.View.VISIBLE else android.view.View.GONE
        burnButton.isEnabled = canBurn()
        burnButton.text = if (busy) "Gravando e verificando…" else "Gravar páginas pendentes"
    }

    private fun canBurn(): Boolean =
        !session.busy && !session.transport.isSimulator && session.transport.isConnected &&
            session.fresh && session.transport.signature().equals(session.ini.signature, ignoreCase = true) &&
            session.ecu.dirtyPages().any { it >= 0 } && ::motorOff.isInitialized && motorOff.isChecked
}
