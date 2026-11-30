package com.example.tunerstudioandroid.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.example.tunerstudioandroid.AppPalette
import com.example.tunerstudioandroid.StudioSession
import com.google.android.material.bottomsheet.BottomSheetDialog

class ReadEcuSheet(
    private val context: Context,
    private val session: StudioSession,
    private val palette: AppPalette,
    private val onSaveCopy: () -> Unit,
    private val onRead: (onSuccess: () -> Unit) -> Unit
) {
    private val dialog = BottomSheetDialog(context)
    private val dp = { value: Int -> SpeedroidDesign.dp(context, value) }
    private lateinit var acknowledgement: CheckBox
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var readButton: com.google.android.material.button.MaterialButton

    fun show() {
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(20))
        }
        body.addView(SpeedroidDesign.text(context, "Ler da ECU", 20f, palette.text, 0, 8).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        body.addView(SpeedroidDesign.text(
            context,
            "Esta leitura substitui a cópia local por todas as páginas recebidas da ECU. As edições locais pendentes serão descartadas se a leitura terminar com sucesso.",
            14f,
            palette.warning,
            0,
            8
        ))
        val dirty = session.ecu.dirtyPages().filter { it >= 0 }.sorted()
        body.addView(SpeedroidDesign.text(
            context,
            if (dirty.isEmpty()) "Não há páginas pendentes." else
                "Páginas locais pendentes que serão substituídas: ${dirty.joinToString { (it + 1).toString() }}",
            14f,
            palette.text,
            0,
            4
        ))
        val saveCopy = SpeedroidDesign.button(
            context,
            "Salvar cópia MSQ antes da leitura",
            palette,
            SpeedroidDesign.ButtonStyle.TEXT,
            onSaveCopy
        )
        saveCopy.contentDescription = "Salvar uma cópia local dos ajustes antes de ler a ECU"
        body.addView(saveCopy)
        acknowledgement = CheckBox(context).apply {
            text = "Entendo que os ajustes locais serão substituídos"
            setTextColor(palette.text)
            minHeight = dp(48)
        }
        body.addView(acknowledgement)
        status = SpeedroidDesign.text(context, "", 13f, palette.muted, 0, 4)
        body.addView(status)
        progress = ProgressBar(context).apply { isIndeterminate = true }
        body.addView(progress, LinearLayout.LayoutParams(dp(36), dp(36)).apply { gravity = Gravity.CENTER })
        readButton = SpeedroidDesign.button(
            context,
            "Ler e substituir ajustes locais",
            palette,
            SpeedroidDesign.ButtonStyle.OUTLINE
        ) {
            if (canRead()) onRead { dialog.dismiss() }
        }.apply { setTextColor(palette.muted) }
        body.addView(readButton, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(SpeedroidDesign.Space.SMALL)
        })
        acknowledgement.setOnCheckedChangeListener { _, _ -> refresh() }
        dialog.setContentView(ScrollView(context).apply { addView(body) })
        dialog.setOnShowListener { refresh() }
        refresh()
        dialog.show()
    }

    fun refresh() {
        if (!::status.isInitialized || !dialog.isShowing) return
        val busy = session.busy
        val simulator = session.transport.isSimulator
        val connected = session.transport.isConnected
        val fresh = session.fresh
        val signatureMatches = session.transport.signature().equals(session.ini.signature, ignoreCase = true)
        status.text = when {
            busy -> "Leitura em andamento…"
            simulator -> "A demonstração não oferece leitura da ECU."
            !connected -> "Conecte a ECU para continuar."
            !signatureMatches -> "A assinatura do firmware não corresponde ao INI carregado."
            !fresh -> "Aguardando telemetria recente da ECU."
            !acknowledgement.isChecked -> "Confirme que deseja substituir os ajustes locais."
            else -> ""
        }
        progress.visibility = if (busy) View.VISIBLE else View.GONE
        readButton.isEnabled = canRead()
    }

    private fun canRead(): Boolean =
        !session.busy && !session.transport.isSimulator && session.transport.isConnected &&
            session.fresh && session.transport.signature().equals(session.ini.signature, ignoreCase = true) &&
            ::acknowledgement.isInitialized && acknowledgement.isChecked
}
