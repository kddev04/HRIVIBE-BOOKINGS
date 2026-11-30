package com.hrivibe.desk

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Rupees booked per month for the year: gold bars, this month outlined, J F M ... under them. */
class Bars(ctx: Context) : View(ctx) {
    var months: List<Pair<YearMonth, Long>> = emptyList()
        set(v) { field = v; contentDescription = describe(); invalidate() }
    var current: YearMonth = YearMonth.now()

    private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.GOLD }
    private val empty = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.PANEL2 }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.BONE; style = Paint.Style.STROKE; strokeWidth = ctx.dp(1.5f).toFloat() }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.DIM; textSize = ctx.dp(11).toFloat(); textAlign = Paint.Align.CENTER }
    private val value = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.BONE; textSize = ctx.dp(10).toFloat(); textAlign = Paint.Align.CENTER }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), context.dp(150))

    override fun onDraw(c: Canvas) {
        if (months.isEmpty()) return
        val top = context.dp(16).toFloat()
        val base = height - context.dp(20).toFloat()
        val slot = width / months.size.toFloat()
        val max = months.maxOf { it.second }.coerceAtLeast(1L)
        val r = context.dp(3).toFloat()
        months.forEachIndexed { i, (ym, v) ->
            val x0 = i * slot + slot * 0.18f
            val x1 = (i + 1) * slot - slot * 0.18f
            val h = if (v == 0L) context.dp(3).toFloat() else (base - top) * v / max
            val rect = RectF(x0, base - h, x1, base)
            c.drawRoundRect(rect, r, r, if (v == 0L) empty else bar)
            if (ym == current) c.drawRoundRect(RectF(x0 - 3, top - 2, x1 + 3, base + 2), r, r, ring)
            if (v > 0 && v == months.maxOf { it.second }) c.drawText(short(v), (x0 + x1) / 2, base - h - context.dp(4), value)
            c.drawText(ym.month.getDisplayName(java.time.format.TextStyle.NARROW, Locale.ENGLISH), (x0 + x1) / 2, height - context.dp(4).toFloat(), label)
        }
    }

    private fun short(v: Long) = when {
        v >= 100_000 -> "₹" + String.format(Locale.ENGLISH, "%.1fL", v / 100_000.0).replace(".0L", "L")
        v >= 1_000 -> "₹${v / 1_000}k"
        else -> "₹$v"
    }

    private fun describe() = "Rupees booked per month: " + months.joinToString(", ") {
        it.first.format(DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)) + " " + Money.fmt(it.second)
    }
}
