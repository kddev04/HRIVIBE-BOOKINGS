package com.hrivibe.desk

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.cos
import kotlin.math.sin

/**
 * The month grid from the whiteboard, Monday first.
 * Marks around a date follow the board: ○ enquiry, △ date on hold, ✸ confirmed.
 * The small letters under a date say where each booking came from: E W I C (S = website).
 */
class MonthView(ctx: Context) : View(ctx) {
    var month: YearMonth = YearMonth.now()
        set(v) { field = v; requestLayout(); invalidate() }
    var bookings: List<Booking> = emptyList()
        set(v) { field = v; invalidate() }
    var selected: LocalDate? = null
        set(v) { field = v; invalidate() }
    var onPick: ((LocalDate) -> Unit)? = null

    private val headH = ctx.dp(30).toFloat()
    private val cellH = ctx.dp(62).toFloat()
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = ctx.dp(17).toFloat(); typeface = MEDIUM }
    private val head = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = ctx.dp(13).toFloat(); typeface = DISPLAY; color = C.DIM }
    private val letter = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = ctx.dp(11).toFloat(); typeface = DISPLAY }
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(2).toFloat(); strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    private fun firstOffset() = month.atDay(1).dayOfWeek.value - 1 // Monday = 0
    private fun rows() = (firstOffset() + month.lengthOfMonth() + 6) / 7

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (headH + rows() * cellH).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val cw = width / 7f
        "MTWTFSS".forEachIndexed { i, c -> canvas.drawText(c.toString(), cw * i + cw / 2, headH * 0.7f, head) }

        val today = LocalDate.now()
        val byDay = bookings.filter { it.status != "declined" }.groupBy { it.localDate }
        val off = firstOffset()
        for (d in 1..month.lengthOfMonth()) {
            val date = month.atDay(d)
            val idx = off + d - 1
            val cx = cw * (idx % 7) + cw / 2
            val top = headH + cellH * (idx / 7)
            val cy = top + cellH * 0.40f

            if (date == selected) {
                fill.color = C.PANEL2
                rect.set(cx - cw / 2 + 3, top + 3, cx + cw / 2 - 3, top + cellH - 3)
                canvas.drawRoundRect(rect, context.dp(10).toFloat(), context.dp(10).toFloat(), fill)
            }

            val list = byDay[date].orEmpty()
            val r = minOf(cw, cellH) * 0.30f
            if (list.isNotEmpty()) {
                val lead = list.maxByOrNull { rank(it.status) }!!
                mark.color = channel(lead.source).color
                when {
                    lead.status == "confirmed" || lead.status == "done" -> star(canvas, cx, cy, r * 1.18f)
                    lead.status == "tentative" -> triangle(canvas, cx, cy, r * 1.2f)
                    else -> canvas.drawCircle(cx, cy, r, mark)
                }
                val letters = list.map { channel(it.source) }.distinctBy { it.key }.take(4)
                val step = context.dp(10).toFloat()
                var lx = cx - step * (letters.size - 1) / 2
                for (ch in letters) {
                    letter.color = ch.color
                    canvas.drawText(ch.letter, lx, top + cellH * 0.90f, letter)
                    lx += step
                }
            }

            num.color = when {
                date == today -> C.GOLD
                date.isBefore(today) -> 0x66EFE7D9
                else -> C.BONE
            }
            num.isUnderlineText = date == today
            canvas.drawText(d.toString(), cx, cy + num.textSize * 0.36f, num)
        }
    }

    private fun rank(s: String) = when (s) { "confirmed", "done" -> 3; "tentative" -> 2; else -> 1 }

    private fun triangle(c: Canvas, cx: Float, cy: Float, r: Float) {
        path.reset()
        path.moveTo(cx, cy - r)
        path.lineTo(cx + r * 0.98f, cy + r * 0.72f)
        path.lineTo(cx - r * 0.98f, cy + r * 0.72f)
        path.close()
        c.drawPath(path, mark)
    }

    private fun star(c: Canvas, cx: Float, cy: Float, r: Float) {
        path.reset()
        val points = 10
        for (i in 0 until points * 2) {
            val rr = if (i % 2 == 0) r else r * 0.74f
            val a = Math.PI * i / points - Math.PI / 2
            val x = cx + (rr * cos(a)).toFloat()
            val y = cy + (rr * sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        c.drawPath(path, mark)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            val cw = width / 7f
            val row = ((e.y - headH) / cellH).toInt()
            val col = (e.x / cw).toInt().coerceIn(0, 6)
            val d = row * 7 + col - firstOffset() + 1
            if (e.y > headH && d in 1..month.lengthOfMonth()) {
                val date = month.atDay(d)
                selected = date
                onPick?.invoke(date)
            }
        }
        return true
    }
}
