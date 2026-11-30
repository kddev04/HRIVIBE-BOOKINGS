package com.hrivibe.desk

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pads a root view clear of the status bar, nav bar and keyboard. */
fun Activity.fitBars(root: View) {
    if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
    root.setOnApplyWindowInsetsListener { v, insets ->
        if (Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
            v.setPadding(i.left, i.top, i.right, i.bottom)
        } else {
            @Suppress("DEPRECATION")
            v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
        }
        insets
    }
}

/**
 * "Just talk": listens for the chosen number of seconds (15 / 30 / 45 / 60), shows the words live,
 * and turns them into booking fields as they arrive. The text box can be corrected by hand.
 */
class CaptureActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var endsAt = 0L
    private var heardAnything = false
    private var partial = ""

    private var source = "call"
    private var contact = ""
    private var bookingId: String? = null

    private lateinit var input: EditText
    private lateinit var partialView: TextView
    private lateinit var status: TextView
    private lateinit var mic: TextView
    private lateinit var bar: View
    private lateinit var barTrack: FrameLayout
    private lateinit var fieldsBox: LinearLayout
    private lateinit var sourceRow: LinearLayout
    private lateinit var lengthRow: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        App.ensure(this)
        source = intent.getStringExtra("source") ?: "call"
        contact = intent.getStringExtra("contact").orEmpty()
        bookingId = intent.getStringExtra("bookingId")
        Notify.cancel(this, Notify.ID_AFTER_CALL)
        build()
        intent.getStringExtra("transcript")?.let { input.setText(it) }
        if (savedInstanceState == null && intent.getStringExtra("transcript") == null) startListening()
    }

    private fun build() {
        val scroll = ScrollView(this).apply { isFillViewport = true; setBackgroundColor(C.INK) }
        val col = vbox().apply { setPadding(dp(20), dp(16), dp(20), dp(24)) }
        scroll.addView(col)

        val top = col.put(hbox())
        top.put(display("Note a booking", 28f), 0, WRAP, weight = 1f)
        top.put(text("Close", 15f, C.DIM, MEDIUM).apply {
            setPadding(dp(12), dp(10), 0, dp(10)); setOnClickListener { finish() }
        }, WRAP, WRAP)
        val who = if (contact.isNotBlank()) "Call with $contact. " else ""
        col.put(text("${who}Say it out loud, or repeat it back to them: date, time, crowd, occasion, venue, how long, line-up.", 15f, C.DIM), top = 4)

        sourceRow = col.put(hbox(), top = 18)
        lengthRow = col.put(hbox(), top = 10)
        renderChips()

        // mic + countdown
        val micRow = col.put(hbox(), top = 22)
        mic = micRow.put(text("", 15f, C.BONE, MEDIUM).apply {
            gravity = Gravity.CENTER
            setOnClickListener { if (listening) stopListening() else startListening() }
        }, dp(96), dp(96), end = 18)
        val right = micRow.put(vbox(), 0, WRAP, weight = 1f)
        status = right.put(text("", 16f, C.BONE, MEDIUM))
        barTrack = right.put(FrameLayout(this).apply { background = rounded(C.PANEL2, dp(3).toFloat()) }, MATCH, dp(6), top = 12)
        bar = View(this).apply { background = rounded(C.GOLD, dp(3).toFloat()) }
        barTrack.addView(bar, FrameLayout.LayoutParams(0, MATCH))

        col.put(label("What was said (fix anything here)"), top = 24)
        input = col.put(field("", "Words show up here as you talk. You can also type.", multi = true).apply { minLines = 4 }, top = 6)
        partialView = col.put(text("", 15f, C.DIM).apply { visibility = View.GONE }, top = 6)
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = renderFields()
        })

        col.put(label("Picked up so far"), top = 22)
        fieldsBox = col.put(card(), top = 6)

        // Hritik decides what the call was: nothing is held or confirmed on the calendar by itself
        col.put(text("Save it as:", 14f, C.DIM), top = 22)
        val decide = col.put(hbox(), top = 8)
        decide.put(button("Hold date") { save("tentative") }, 0, WRAP, weight = 1f, end = 8)
        decide.put(button("Confirm", primary = true) { save("confirmed") }, 0, WRAP, weight = 1f)
        val actions = col.put(hbox(), top = 10)
        actions.put(button("Discard") { finish() }, 0, WRAP, weight = 1f, end = 8)
        actions.put(button("Just an enquiry") { save(null) }, 0, WRAP, weight = 1.4f)

        setContentView(scroll)
        fitBars(scroll)
        renderMic()
        renderFields()
    }

    private fun renderChips() {
        sourceRow.removeAllViews()
        listOf("call", "whatsapp", "instagram", "email").forEach { key ->
            sourceRow.put(chip(channel(key).label, key == source) { source = key; renderChips() }, WRAP, WRAP, end = 8)
        }
        lengthRow.removeAllViews()
        lengthRow.put(text("Listen for", 14f, C.DIM), WRAP, WRAP, end = 10)
        listOf(15, 30, 45, 60).forEach { s ->
            lengthRow.put(chip("${s}s", s == Prefs.listenSeconds) {
                Prefs.listenSeconds = s
                if (listening) endsAt = SystemClock.elapsedRealtime() + s * 1000L
                renderChips()
            }, WRAP, WRAP, end = 8)
        }
    }

    private fun renderMic() {
        mic.text = if (listening) "Stop" else "Listen"
        mic.setTextColor(if (listening) 0xFFFFFFFF.toInt() else C.INK)
        mic.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (listening) C.EMBER else C.GOLD)
        }
        if (!listening) {
            bar.layoutParams = bar.layoutParams.apply { width = 0 }
            if (status.text.isNullOrBlank() || status.text.startsWith("Listening")) status.text = "Tap to listen"
        }
    }

    private fun renderFields() {
        val text = input.text.toString() + if (partial.isNotBlank()) " $partial" else ""
        val f = Parser.parse(text)
        fieldsBox.removeAllViews()
        val show = listOf("date", "time", "attendees", "type", "genre", "venue", "city", "duration", "lineup", "name", "budget")
        val labels = FIELDS.toMap() + ("budget" to "Budget")
        for (k in show) {
            val v = f[k]
            if (v == null && k in setOf("genre", "city", "name", "budget")) continue
            val row = fieldsBox.put(hbox(), top = if (fieldsBox.childCount == 0) 0 else 8)
            row.put(text(labels[k] ?: k, 14f, C.DIM), dp(124), WRAP)
            row.put(text(v?.let { pretty(k, it) } ?: "not yet", 15f, if (v != null) C.BONE else 0x55EFE7D9, if (v != null) MEDIUM else null), 0, WRAP, weight = 1f)
        }
    }

    private fun pretty(k: String, v: String): String = when (k) {
        "date" -> runCatching { LocalDate.parse(v).format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)) }.getOrDefault(v)
        "time" -> runCatching { java.time.LocalTime.parse(v).format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)).lowercase(Locale.ENGLISH) }.getOrDefault(v)
        else -> v
    }

    // ---------- speech ----------

    private fun startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 7)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "This phone has no speech recogniser. Type the details instead."
            return
        }
        listening = true
        heardAnything = false
        endsAt = SystemClock.elapsedRealtime() + Prefs.listenSeconds * 1000L
        status.text = "Listening…"
        renderMic()
        session()
        tick()
    }

    private fun session() {
        recognizer?.destroy()
        val r = SpeechRecognizer.createSpeechRecognizer(this)
        r.setRecognitionListener(listener)
        recognizer = r
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
        })
    }

    private fun timeLeft() = endsAt - SystemClock.elapsedRealtime()

    private fun tick() {
        if (!listening) return
        val left = timeLeft()
        if (left <= 0) { stopListening(); return }
        val total = Prefs.listenSeconds * 1000f
        bar.layoutParams = bar.layoutParams.apply { width = (barTrack.width * (1f - left / total)).toInt() }
        bar.requestLayout()
        status.text = "Listening… ${(left + 999) / 1000}s left"
        handler.postDelayed({ tick() }, 200)
    }

    private fun stopListening() {
        listening = false
        recognizer?.stopListening() // final words still arrive in onResults
        status.text = if (heardAnything) "Done. Check the fields, then save." else status.text
        renderMic()
    }

    private fun append(words: String) {
        if (words.isBlank()) return
        heardAnything = true
        val cur = input.text.toString().trimEnd()
        input.setText(if (cur.isEmpty()) words else "$cur. $words")
        input.setSelection(input.text.length)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {
            if (listening) mic.scaleX = 1f + (rmsdB.coerceIn(0f, 10f) / 60f).also { mic.scaleY = 1f + it }
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(b: Bundle?) {
            partial = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            partialView.text = partial
            partialView.visibility = if (partial.isBlank()) View.GONE else View.VISIBLE
            renderFields()
        }

        override fun onResults(b: Bundle?) {
            partial = ""
            partialView.visibility = View.GONE
            append(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
            // the recogniser stops after a pause; keep going until the chosen time is up
            if (listening && timeLeft() > 1200) session() else if (listening) stopListening()
        }

        override fun onError(error: Int) {
            if (!listening) return
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    if (timeLeft() > 1200) { session(); return }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                    if (timeLeft() > 1200) { handler.postDelayed({ if (listening) session() }, 400); return }
            }
            listening = false
            status.text = when {
                error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is off."
                Prefs.callActive && !heardAnything -> "Android is keeping the mic for the call. Put the call on speaker, or tap Listen right after you hang up."
                error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "No internet for speech. Type the details, or try again."
                heardAnything -> "Done. Check the fields, then save."
                else -> "Didn't catch that. Tap Listen to try again."
            }
            renderMic()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 7 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startListening()
        else if (requestCode == 7) status.text = "Without the microphone you can still type the details."
    }

    // ---------- save ----------

    /** [status] null keeps it an enquiry; "tentative" / "confirmed" are Hritik's own call. */
    private fun save(status: String?, force: Boolean = false) {
        listening = false
        recognizer?.cancel()
        val said = input.text.toString().trim()
        val b = bookingId?.let { Store.get(it) } ?: Booking.create(source)
        if (bookingId == null) b.source = source
        Parser.parse(said).forEach { (k, v) -> if (v.isNotBlank()) b[k] = v }
        if (contact.isNotBlank() && b["contact"].isBlank()) b["contact"] = contact
        if (status != null) {
            if (b.localDate == null) {
                this.status.text = "No date heard yet. Say or type the date, or save it as just an enquiry."
                return
            }
            val clash = Store.clashes(b).firstOrNull()
            if (clash != null && !force) {
                android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("${b.whenText().substringBefore(" ·")} is already taken")
                    .setMessage("${clash.title} is ${STATUS_LABEL[clash.status]} that day. Save this one anyway?")
                    .setPositiveButton("Save anyway") { _, _ -> save(status, force = true) }
                    .setNegativeButton("Just an enquiry") { _, _ -> save(null) }
                    .show()
                return
            }
            b.status = status
        }
        if (said.isNotEmpty()) {
            val stamp = LocalDate.now().format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
            b["notes"] = listOf(b["notes"], "${channel(source).label} notes, $stamp: $said")
                .filter { it.isNotBlank() }.joinToString("\n").takeLast(2000)
        }
        Store.save(b)
        Notify.cancel(this, Notify.ID_AFTER_CALL) // noted, so the "was that a booking?" prompt is answered
        startActivity(Intent(this, BookingActivity::class.java).putExtra("id", b.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    // the bubble would sit on top of this screen; tuck it away while noting, bring it back after
    override fun onResume() { super.onResume(); Bubble.hide(this) }
    override fun onPause() {
        super.onPause()
        if (Prefs.callActive && Prefs.callBubble) Bubble.show(this)
    }

    override fun onDestroy() {
        listening = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }
}
