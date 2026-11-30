package com.example.tunerstudioandroid.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.graphics.ColorUtils
import com.example.tunerstudioandroid.AppPalette
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Canvas-rendered map values with transparent, individually accessible cell targets. */
class MapGridView(
    context: Context,
    val zBins: String,
    private val rows: List<List<Cell>>,
    private val palette: AppPalette,
    initialSelection: Set<CellKey> = emptySet(),
    private val initialFocus: CellKey? = null,
    private val onSelectionChanged: (Set<CellKey>) -> Unit = {},
    private val onCellTap: (Cell) -> Unit = {},
    private val onFocusConsumed: (CellKey) -> Unit = {}
) : ViewGroup(context) {
    data class CellKey(val zBins: String, val row: Int, val column: Int)

    data class Cell(
        val key: CellKey,
        val index: Int,
        val label: String,
        val description: String,
        val fillColor: Int,
        val textColor: Int,
        val path: String,
        val location: TuningJournal.Location? = null
    )

    private val density = resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).roundToInt()
    private val columns = rows.maxOfOrNull { it.size } ?: 0
    private val cellHeight = max(dp(48), (48f * resources.configuration.fontScale * density).roundToInt())
    val cellWidthPx: Int get() = cellWidth
    private val textSize = 13f * resources.configuration.fontScale * density
    private val textSizePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = this@MapGridView.textSize
        typeface = android.graphics.Typeface.MONOSPACE
    }
    private val cellWidth = max(
        dp(64),
        min(
            dp(112),
            (rows.flatten().maxOfOrNull { ceil(textSizePaint.measureText(it.label)).toInt() } ?: 0) + dp(18)
        )
    )
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1).toFloat()
        color = palette.border
    }
    private val focusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2).toFloat()
        color = palette.accent
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = this@MapGridView.textSize
        typeface = android.graphics.Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
    }
    private val targetCells = mutableListOf<View>()
    private val cellByKey = rows.flatten().associateBy { it.key }
    private var selected = initialSelection.filterTo(mutableSetOf()) { it in cellByKey }
    private var downKey: CellKey? = null
    private var downAt = 0L
    private var rangeAnchor: Pair<Int, Int>? = null
    private var draggingRange = false

    init {
        setWillNotDraw(false)
        isFocusable = false
        isClickable = true
        rows.forEachIndexed { rowIndex, row ->
            row.forEachIndexed { columnIndex, cell ->
                val target = View(context).apply {
                    tag = cell.key
                    contentDescription = cell.description
                    isFocusable = true
                    isClickable = true
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                    background = RippleDrawable(
                        ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.accent, 64)),
                        ColorDrawable(android.graphics.Color.TRANSPARENT),
                        null
                    )
                    setOnClickListener {
                        if (cell.key !in selected || selected.size <= 1) selectOnly(cell.key)
                        onCellTap(cell)
                    }
                    setOnLongClickListener {
                        beginRange(rowIndex, columnIndex)
                        true
                    }
                }
                targetCells += target
                addView(target, LayoutParams(cellWidth, cellHeight))
            }
        }
    }

    fun selectedCells(): Set<CellKey> = selected.toSet()

    fun selectCell(key: CellKey): Boolean {
        if (key.zBins != zBins) return false
        val target = targetCells.firstOrNull { it.tag == key } ?: return false
        selectOnly(key)
        post {
            target.requestFocus()
            target.requestRectangleOnScreen(Rect(0, 0, target.width, target.height), true)
        }
        return true
    }

    fun selectAll() {
        select(cellByKey.keys)
    }

    fun selectRow(rawRow: Int) {
        select(rows.flatten().filter { it.key.row == rawRow }.mapTo(mutableSetOf()) { it.key })
    }

    fun selectColumn(rawColumn: Int) {
        select(rows.flatten().filter { it.key.column == rawColumn }.mapTo(mutableSetOf()) { it.key })
    }

    private fun selectOnly(key: CellKey) = select(setOf(key))

    private fun select(keys: Set<CellKey>) {
        if (selected == keys) return
        selected = keys.toMutableSet()
        invalidate()
        onSelectionChanged(selected.toSet())
    }

    private fun beginRange(row: Int, column: Int) {
        rangeAnchor = row to column
        draggingRange = true
        select(setOf(rows[row][column].key))
        parent?.requestDisallowInterceptTouchEvent(true)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        initialFocus?.let { key ->
            post {
                if (selectCell(key)) onFocusConsumed(key)
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredWidth = columns * cellWidth + paddingLeft + paddingRight
        val desiredHeight = rows.size * cellHeight + paddingTop + paddingBottom
        setMeasuredDimension(
            resolveSize(desiredWidth, widthMeasureSpec),
            resolveSize(desiredHeight, heightMeasureSpec)
        )
        targetCells.forEach { child ->
            child.measure(
                MeasureSpec.makeMeasureSpec(cellWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cellHeight, MeasureSpec.EXACTLY)
            )
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        targetCells.forEachIndexed { index, child ->
            val row = if (columns == 0) 0 else index / columns
            val column = if (columns == 0) 0 else index % columns
            val x = paddingLeft + column * cellWidth
            val y = paddingTop + row * cellHeight
            child.layout(x, y, x + cellWidth, y + cellHeight)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        rows.forEachIndexed { rowIndex, row ->
            row.forEachIndexed { columnIndex, cell ->
                val left = paddingLeft + columnIndex * cellWidth
                val top = paddingTop + rowIndex * cellHeight
                val rect = android.graphics.RectF(
                    left.toFloat(), top.toFloat(), (left + cellWidth).toFloat(), (top + cellHeight).toFloat()
                )
                val isSelected = cell.key in selected
                fillPaint.color = if (isSelected) ColorUtils.blendARGB(cell.fillColor, palette.secondary, .22f) else cell.fillColor
                canvas.drawRect(rect, fillPaint)
                canvas.drawRect(rect, borderPaint)
                if (isSelected) canvas.drawRect(rect, focusPaint)
                textPaint.color = cell.textColor
                val text = TextUtils.ellipsize(
                    cell.label,
                    TextPaint(textPaint),
                    (cellWidth - dp(12)).toFloat(),
                    TextUtils.TruncateAt.END
                ).toString()
                val baseline = top + (cellHeight - textPaint.ascent() - textPaint.descent()) / 2f
                canvas.drawText(text, left + cellWidth / 2f, baseline, textPaint)
            }
        }
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downAt = event.eventTime
                downKey = cellAt(event.x, event.y)?.key
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!draggingRange && downKey != null && event.eventTime - downAt >= ViewConfiguration.getLongPressTimeout()) {
                    val anchor = downKey!!
                    val row = rows.indexOfFirst { row -> row.any { it.key == anchor } }
                    val column = rows.getOrNull(row)?.indexOfFirst { it.key == anchor } ?: -1
                    if (row >= 0 && column >= 0) beginRange(row, column)
                }
                return draggingRange
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> return draggingRange
        }
        return draggingRange
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!draggingRange) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> cellAt(event.x, event.y)?.let { updateRange(it) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                cellAt(event.x, event.y)?.let { updateRange(it) }
                draggingRange = false
                rangeAnchor = null
                downKey = null
            }
        }
        return true
    }

    private fun updateRange(cell: Cell) {
        val anchor = rangeAnchor ?: return
        val currentRow = rows.indexOfFirst { row -> row.any { it.key == cell.key } }
        val currentColumn = rows.getOrNull(currentRow)?.indexOfFirst { it.key == cell.key } ?: return
        if (currentRow < 0) return
        val minRow = min(anchor.first, currentRow)
        val maxRow = max(anchor.first, currentRow)
        val minColumn = min(anchor.second, currentColumn)
        val maxColumn = max(anchor.second, currentColumn)
        val range = rows.subList(minRow, maxRow + 1)
            .flatMap { it.subList(minColumn, (maxColumn + 1).coerceAtMost(it.size)) }
            .mapTo(mutableSetOf()) { it.key }
        select(range)
    }

    private fun cellAt(x: Float, y: Float): Cell? {
        val column = ((x - paddingLeft) / cellWidth).toInt()
        val row = ((y - paddingTop) / cellHeight).toInt()
        return rows.getOrNull(row)?.getOrNull(column)
    }
}
