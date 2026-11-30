package com.example.tunerstudioandroid.ui

/** UI state derived from the live session snapshot. It has no Android dependencies. */
enum class ConnectionState(val label: String, val panelLabel: String) {
    DEMO("DEMONSTRAÇÃO", "DEMONSTRAÇÃO"),
    CONNECTING("CONECTANDO", "AGUARDE"),
    ERROR("ERRO", "ERRO"),
    BUSY("AGUARDE", "AGUARDE"),
    CONNECTED_FRESH("CONECTADO", "CONECTADO"),
    CONNECTED_STALE("SEM TELEMETRIA", "SEM TELEMETRIA"),
    DISCONNECTED("DESCONECTADO", "DESCONECTADO"),
    OFFLINE("OFFLINE", "OFFLINE");

    companion object {
        fun derive(
            isSimulator: Boolean,
            connectionProgress: Double?,
            isConnected: Boolean,
            fresh: Boolean,
            busy: Boolean,
            error: String?,
            attemptedConnection: Boolean
        ): ConnectionState = when {
            isSimulator -> DEMO
            busy && !isConnected && connectionProgress != null && connectionProgress in 0.0..<100.0 -> CONNECTING
            error != null && !isConnected -> ERROR
            isConnected && busy -> BUSY
            isConnected && fresh -> CONNECTED_FRESH
            isConnected && !fresh -> CONNECTED_STALE
            !isConnected && attemptedConnection -> DISCONNECTED
            else -> OFFLINE
        }
    }
}
