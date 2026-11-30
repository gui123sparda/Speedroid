package com.example.tunerstudioandroid.dashboard

import android.graphics.Canvas
import android.graphics.Paint
import android.text.TextPaint
import android.text.TextUtils
import com.example.tunerstudioandroid.AppPalette

class PanelStatusIndicator(private val bounds: DashGeometry.Box, private val palette: AppPalette) {
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = (bounds.height * .36).toFloat().coerceAtMost(17f)
    }
    private var connection = ""
    private var vss = ""
    private var connectionColor = palette.muted
    private var displayConnection = ""
    private var displayVss = ""
    val description: String get() = if (connection.isEmpty()) "" else "$connection · $vss"

    fun update(connection: String, vss: String, color: Int) {
        connectionColor = color
        if (this.connection == connection && this.vss == vss) return
        this.connection = connection
        this.vss = vss
        val available = (bounds.width - 16).toFloat()
        displayConnection = TextUtils.ellipsize(connection, paint, available, TextUtils.TruncateAt.END).toString()
        displayVss = TextUtils.ellipsize(vss, paint, available, TextUtils.TruncateAt.END).toString()
    }

    fun draw(canvas: Canvas) {
        if (connection.isEmpty()) return
        val left = bounds.x.toFloat()
        val top = bounds.y.toFloat()
        val right = (bounds.x + bounds.width).toFloat()
        val bottom = (bounds.y + bounds.height).toFloat()
        paint.style = Paint.Style.FILL
        paint.color = palette.surface
        canvas.drawRoundRect(left, top, right, bottom, 6f, 6f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = palette.border
        canvas.drawRoundRect(left, top, right, bottom, 6f, 6f, paint)
        paint.style = Paint.Style.FILL
        paint.color = connectionColor
        canvas.drawText(displayConnection, left + 8f, top + (bounds.height * .43).toFloat(), paint)
        paint.color = palette.muted
        canvas.drawText(displayVss, left + 8f, top + (bounds.height * .85).toFloat(), paint)
    }
}
