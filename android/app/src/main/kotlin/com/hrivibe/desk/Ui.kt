package com.hrivibe.desk

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

/** Palette lifted from the website: ink, bone, Raat Humaari gold, HRIVIBE ember. */
object C {
    const val INK = 0xFF0B0B0C.toInt()
    const val PANEL = 0xFF17161A.toInt()
    const val PANEL2 = 0xFF222026.toInt()
    const val LINE = 0x29EFE7D9
    const val BONE = 0xFFEFE7D9.toInt()
    const val BONE2 = 0xFFCFC6B7.toInt()
    val DIM = 0xA3EFE7D9.toInt()
    const val GOLD = 0xFFF0D24A.toInt()
    const val EMBER = 0xFFE0482F.toInt()
}

/** The whiteboard: E-mail, WhatsApp, Instagram, Call. Website enquiries get S. */
data class Channel(val key: String, val letter: String, val label: String, val color: Int)

val CHANNELS = listOf(
    Channel("call", "C", "Calls", C.GOLD),
    Channel("whatsapp", "W", "WhatsApp", 0xFF5CC98F.toInt()),
    Channel("instagram", "I", "Instagram", 0xFFE6649E.toInt()),
    Channel("email", "E", "Email", 0xFF8FA8DC.toInt()),
    Channel("website", "S", "Website", C.BONE2),
)

fun channel(key: String) = CHANNELS.firstOrNull { it.key == key } ?: CHANNELS.last()

fun statusColor(s: String) = when (s) {
    "confirmed", "done" -> C.GOLD
    "tentative" -> C.EMBER
    "declined" -> 0xFF6E6A66.toInt()
    else -> C.BONE2
}

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Number): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

val DISPLAY: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

fun Context.text(s: CharSequence, size: Float = 16f, color: Int = C.BONE, weight: Typeface? = null): TextView =
    TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        weight?.let { typeface = it }
        setLineSpacing(0f, 1.18f)
    }

fun Context.display(s: CharSequence, size: Float = 30f, color: Int = C.BONE) = text(s, size, color, DISPLAY).apply {
    isAllCaps = true
    letterSpacing = 0.01f
    setLineSpacing(0f, 1.0f)
}

/** Small label above a value. Sentence case, not shouty tracked caps. */
fun Context.label(s: CharSequence, color: Int = C.DIM) = text(s, 13f, color, MEDIUM)

fun Context.vbox(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
fun Context.hbox(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

fun rounded(color: Int, radius: Float, strokePx: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius
    if (strokePx > 0) setStroke(strokePx, strokeColor)
}

fun ripple(bg: GradientDrawable) = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), bg, null)

fun Context.card(): LinearLayout = vbox().apply {
    background = rounded(C.PANEL, dp(14).toFloat(), dp(1), C.LINE)
    setPadding(dp(16), dp(14), dp(16), dp(14))
}

/** Adds a child with LinearLayout params; returns the child so calls can chain. */
fun <T : View> LinearLayout.put(v: T, w: Int = MATCH, h: Int = WRAP, top: Int = 0, weight: Float = 0f, end: Int = 0): T {
    val lp = LinearLayout.LayoutParams(w, h, weight)
    lp.topMargin = context.dp(top)
    lp.marginEnd = context.dp(end)
    addView(v, lp)
    return v
}

fun Context.button(label: String, primary: Boolean = false, onClick: () -> Unit): TextView = text(label, 16f, if (primary) 0xFFFFFFFF.toInt() else C.BONE, MEDIUM).apply {
    gravity = Gravity.CENTER
    minHeight = dp(52)
    setPadding(dp(18), 0, dp(18), 0)
    background = ripple(
        if (primary) rounded(C.EMBER, dp(26).toFloat())
        else rounded(C.PANEL2, dp(26).toFloat(), dp(1), C.LINE),
    )
    isClickable = true
    isFocusable = true
    setOnClickListener { onClick() }
}

fun Context.chip(label: String, on: Boolean, onClick: () -> Unit): TextView = text(label, 14f, if (on) C.INK else C.BONE2, MEDIUM).apply {
    gravity = Gravity.CENTER
    minHeight = dp(40)
    setPadding(dp(14), 0, dp(14), 0)
    background = ripple(if (on) rounded(C.BONE, dp(20).toFloat()) else rounded(0, dp(20).toFloat(), dp(1), C.LINE))
    setOnClickListener { onClick() }
}

fun Context.pill(label: String, color: Int): TextView = text(label, 12f, color, MEDIUM).apply {
    setPadding(dp(8), dp(2), dp(8), dp(3))
    background = rounded(0, dp(10).toFloat(), dp(1), color)
}

/** Round letter badge: E / W / I / C / S in the channel colour. */
fun Context.badge(ch: Channel, size: Int = 36): TextView = text(ch.letter, size * 0.42f, ch.color, DISPLAY).apply {
    gravity = Gravity.CENTER
    background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(C.PANEL2)
        setStroke(dp(1.5f), ch.color)
    }
    layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
}

fun Context.chipRow(vararg chips: View): HorizontalScrollView = HorizontalScrollView(this).apply {
    isHorizontalScrollBarEnabled = false
    val row = hbox()
    chips.forEach { row.put(it, WRAP, WRAP, end = 8) }
    addView(row)
}

fun Context.field(value: String, hint: String, multi: Boolean = false, password: Boolean = false): EditText = EditText(this).apply {
    setText(value)
    this.hint = hint
    textSize = 16f
    setTextColor(C.BONE)
    setHintTextColor(0x66EFE7D9)
    background = rounded(C.PANEL2, dp(10).toFloat(), dp(1), C.LINE)
    setPadding(dp(14), dp(12), dp(14), dp(12))
    inputType = when {
        password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        multi -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
    }
    if (multi) { minLines = 3; gravity = Gravity.TOP or Gravity.START }
}

/** One booking as a tappable row: channel badge, name, when, what. */
fun Context.bookingRow(b: Booking, onClick: () -> Unit): LinearLayout = hbox().apply {
    setPadding(0, dp(12), 0, dp(12))
    background = ripple(rounded(0, dp(8).toFloat()))
    setOnClickListener { onClick() }
    val ch = channel(b.source)
    put(badge(ch), dp(36), dp(36), end = 14)
    val col = put(vbox(), 0, WRAP, weight = 1f)
    val top = col.put(hbox())
    top.put(text(b.title, 16f, C.BONE, MEDIUM).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, 0, WRAP, weight = 1f, end = 8)
    top.put(pill(STATUS_LABEL[b.status] ?: b.status, statusColor(b.status)), WRAP, WRAP)
    val sub = listOf(b.whenText(), b.summary()).filter { it.isNotBlank() }.joinToString(" · ")
    col.put(text(sub, 14f, C.DIM).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }, top = 2)
    if (b.isGroupLead) col.put(text(b["notes"].lineSequence().first().removePrefix(Booking.GROUP_NOTE).let { "In group: $it" }, 13f, channel("whatsapp").color), top = 2)
}
