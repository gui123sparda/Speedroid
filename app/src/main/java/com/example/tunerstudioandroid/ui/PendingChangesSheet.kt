package com.example.tunerstudioandroid.ui

import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.tunerstudioandroid.AppPalette
import com.example.tunerstudioandroid.StudioSession
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.text.DateFormat
import java.util.Date
import java.util.Locale

class PendingChangesSheet(
    private val context: Context,
    private val session: StudioSession,
    private val palette: AppPalette,
    private val onOpenLocation: ((TuningJournal.Location) -> Unit)? = null,
    private val onChanged: () -> Unit
) {
    private val dialog = BottomSheetDialog(context)
    private val dp = { value: Int -> SpeedroidDesign.dp(context, value) }
    private val timeFormat = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault())

    fun show() {
        val page = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(20))
        }
        val title = SpeedroidDesign.text(context, "Alterações pendentes", 20f, palette.text, 0, 4).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        page.addView(title)
        val scroll = ScrollView(context)
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        page.addView(actions, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(SpeedroidDesign.Space.MEDIUM)
        })

        fun rebuild() {
            list.removeAllViews()
            actions.removeAllViews()
            val dirtyPages = session.ecu.dirtyPages().filter { it >= 0 }.toSortedSet()
            val entries = session.tuningJournal.entries()
            val pagesWithEntries = entries.mapTo(mutableSetOf()) { it.pageIndex }
            val previous = session.tuningJournal.previousSessionDirtyPages.intersect(dirtyPages)
            val noDetails = dirtyPages - pagesWithEntries - previous

            list.addView(SpeedroidDesign.text(
                context,
                "${dirtyPages.size} página(s) aguardando gravação verificada.",
                14f,
                palette.muted,
                0,
                6
            ))
            if (previous.isNotEmpty()) {
                list.addView(SpeedroidDesign.section(context, "Sessões anteriores", 16f, palette.text))
                list.addView(SpeedroidDesign.text(
                    context,
                    previous.sorted().joinToString(" · ") { "Página ${it + 1}" },
                    14f,
                    palette.muted,
                    0,
                    4
                ))
            }
            if (noDetails.isNotEmpty()) {
                list.addView(SpeedroidDesign.section(context, "Páginas sem detalhe nesta sessão", 16f, palette.text))
                list.addView(SpeedroidDesign.text(
                    context,
                    noDetails.sorted().joinToString(" · ") { "Página ${it + 1}" },
                    14f,
                    palette.muted,
                    0,
                    4
                ))
            }
            entries.groupBy { it.pageIndex }.toSortedMap().forEach { (pageIndex, pageEntries) ->
                list.addView(SpeedroidDesign.section(context, "Página ${pageIndex + 1}", 16f, palette.text))
                pageEntries.forEach { change ->
                    val card = SpeedroidDesign.card(context, list, palette, horizontalPaddingDp = 10, verticalPaddingDp = 8)
                    val titleText = change.path + change.location?.description?.let { " · $it" }.orEmpty()
                    card.addView(SpeedroidDesign.text(context, titleText, 13f, palette.text, 0, 2))
                    card.addView(SpeedroidDesign.text(
                        context,
                        "${format(change.oldValue)} → ${format(change.newValue)} · ${timeFormat.format(Date(change.timestamp))}",
                        13f,
                        palette.muted,
                        0,
                        2
                    ))
                    val entryActions = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.END or Gravity.CENTER_VERTICAL
                    }
                    val location = change.location
                    if (location?.zBins != null && location.row != null && location.column != null && onOpenLocation != null) {
                        entryActions.addView(SpeedroidDesign.button(
                            context, "Abrir célula", palette, SpeedroidDesign.ButtonStyle.TEXT
                        ) {
                            dialog.dismiss()
                            onOpenLocation.invoke(location)
                        }, LinearLayout.LayoutParams(-2, -2))
                    }
                    val revert = SpeedroidDesign.button(
                        context, "Reverter", palette, SpeedroidDesign.ButtonStyle.TEXT
                    ) {
                        if (session.revertTuningEntry(change.id)) {
                            rebuild()
                            onChanged()
                        }
                    }.apply {
                        isEnabled = session.tuningJournal.canRevert(change.id)
                        contentDescription = "Reverter ${change.path}"
                    }
                    entryActions.addView(revert, LinearLayout.LayoutParams(-2, -2))
                    card.addView(entryActions, LinearLayout.LayoutParams(-1, -2))
                }
            }

            val close = SpeedroidDesign.button(
                context, "Fechar", palette, SpeedroidDesign.ButtonStyle.TEXT
            ) { dialog.dismiss() }
            actions.addView(close, LinearLayout.LayoutParams(-2, -2))
            if (entries.isNotEmpty()) {
                val revertAll = SpeedroidDesign.button(
                    context, "Reverter tudo", palette, SpeedroidDesign.ButtonStyle.OUTLINE
                ) {
                    session.revertSessionTuning()
                    rebuild()
                    onChanged()
                }
                actions.addView(revertAll, LinearLayout.LayoutParams(-2, -2).apply {
                    marginStart = dp(SpeedroidDesign.Space.SMALL)
                })
            }
        }

        rebuild()
        dialog.setContentView(page)
        dialog.behavior.maxHeight = (context.resources.displayMetrics.heightPixels * 0.82f).toInt()
        dialog.show()
    }

    private fun format(value: Double) = String.format(Locale.getDefault(), "%.3f", value)
}
