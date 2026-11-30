package com.hrivibe.desk

import android.annotation.SuppressLint
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import kotlin.math.abs

/**
 * Watches the phone line. When a call connects, the note bubble floats over the call screen
 * (or a notification appears if the bubble isn't allowed). When it ends, a "was that a booking?"
 * prompt appears. Nothing is recorded unless the artist taps.
 */
class CallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        App.ensure(ctx)
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        @Suppress("DEPRECATION")
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER).orEmpty()

        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> if (number.isNotBlank()) Prefs.lastNumber = number
            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                if (number.isNotBlank()) Prefs.lastNumber = number
                if (Prefs.callActive) return
                Prefs.callActive = true
                Notify.cancel(ctx, Notify.ID_AFTER_CALL)
                if (!Prefs.callBubble) return
                if (Bubble.show(ctx)) {
                    // the overlay is visible first, which is what lets Android 15+ start this from the background
                    runCatching { ctx.startForegroundService(Intent(ctx, BubbleService::class.java)) }
                } else {
                    Notify.duringCall(ctx, Prefs.lastNumber)
                }
            }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                if (!Prefs.callActive) {
                    Prefs.lastNumber = ""
                    return
                }
                Prefs.callActive = false
                Bubble.hide(ctx)
                ctx.stopService(Intent(ctx, BubbleService::class.java))
                if (Prefs.callBubble) Notify.afterCall(ctx, Prefs.lastNumber)
            }
        }
    }
}

/** A draggable HRIVIBE stamp over the call screen. Tap it to start noting. */
object Bubble {
    private var view: View? = null

    fun canShow(ctx: Context) = Settings.canDrawOverlays(ctx)

    @SuppressLint("ClickableViewAccessibility")
    fun show(ctx: Context): Boolean {
        if (view != null) return true
        if (!canShow(ctx)) return false
        val app = ctx.applicationContext
        val wm = app.getSystemService(WindowManager::class.java)
        val size = app.dp(64)

        val frame = FrameLayout(app).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(C.INK)
                setStroke(app.dp(3), C.EMBER)
            }
            elevation = app.dp(8).toFloat()
            contentDescription = "Note this booking"
            val pad = app.dp(5)
            setPadding(pad, pad, pad, pad)
            addView(ImageView(app).apply { setImageResource(R.drawable.logo_stamp) }, FrameLayout.LayoutParams(-1, -1))
        }
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = app.resources.displayMetrics.widthPixels - size - app.dp(12)
            y = app.dp(200)
        }

        val slop = ViewConfiguration.get(app).scaledTouchSlop
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var dragged = false
        frame.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; dragged = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (dragged || abs(dx) > slop || abs(dy) > slop) {
                        dragged = true
                        lp.x = startX + dx.toInt(); lp.y = startY + dy.toInt()
                        runCatching { wm.updateViewLayout(v, lp) }
                    }
                }
                MotionEvent.ACTION_UP -> if (!dragged) {
                    v.performClick()
                    app.startActivity(Notify.captureIntent(app, "call", Prefs.lastNumber))
                }
            }
            true
        }
        return runCatching { wm.addView(frame, lp); view = frame; true }.getOrDefault(false)
    }

    fun hide(ctx: Context) {
        val v = view ?: return
        view = null
        runCatching { ctx.applicationContext.getSystemService(WindowManager::class.java).removeView(v) }
    }
}

/** Keeps the app alive while the bubble is up, so Android doesn't drop it mid-call. */
class BubbleService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        App.ensure(this)
        val pi = android.app.PendingIntent.getActivity(
            this, 12, Notify.captureIntent(this, "call", Prefs.lastNumber),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notify.builder(this, Notify.CH_SERVICE)
            .setContentTitle("On a call")
            .setContentText("Tap the HRIVIBE bubble to note the booking")
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(Notify.ID_DURING_CALL, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(Notify.ID_DURING_CALL, n)
        if (!Prefs.callActive) stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        Bubble.hide(this)
        super.onDestroy()
    }
}
