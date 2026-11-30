package com.example.tunerstudioandroid.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.example.tunerstudioandroid.AppPalette
import com.example.tunerstudioandroid.StudioSession

/** Compact, non-interactive status indicator for the persistent app chrome. */
class StatusChip(context: Context) : TextView(context) {
    private var shownState: ConnectionState? = null
    private var shownPalette: AppPalette? = null

    init {
        textSize = 12f
        typeface = Typeface.DEFAULT_BOLD
        maxLines = 2
        setPadding(
            SpeedroidDesign.dp(context, 10), SpeedroidDesign.dp(context, 5),
            SpeedroidDesign.dp(context, 10), SpeedroidDesign.dp(context, 5)
        )
        isClickable = false
        isFocusable = false
    }

    fun render(session: StudioSession, palette: AppPalette): ConnectionState {
        val state = ConnectionState.derive(
            isSimulator = session.transport.isSimulator,
            connectionProgress = session.connectionProgress,
            isConnected = session.transport.isConnected,
            fresh = session.fresh,
            busy = session.busy,
            error = session.error,
            attemptedConnection = session.attemptedConnection
        )
        if (state == shownState && palette == shownPalette) return state
        shownState = state
        shownPalette = palette
        text = state.label
        val foreground = when (state) {
            ConnectionState.DEMO, ConnectionState.CONNECTED_FRESH -> palette.secondary
            ConnectionState.CONNECTING, ConnectionState.ERROR, ConnectionState.BUSY ->
                if (state == ConnectionState.ERROR) palette.critical else palette.warning
            ConnectionState.CONNECTED_STALE -> palette.warning
            ConnectionState.DISCONNECTED, ConnectionState.OFFLINE -> palette.muted
        }
        setTextColor(foreground)
        background = GradientDrawable().apply {
            setColor(palette.raised)
            cornerRadius = SpeedroidDesign.dp(context, SpeedroidDesign.Radius.CONTROL).toFloat()
            setStroke(SpeedroidDesign.dp(context, 1), palette.border)
        }
        contentDescription = "Estado da conexão: ${state.label}"
        ViewCompat.setAccessibilityHeading(this, false)
        return state
    }
}
