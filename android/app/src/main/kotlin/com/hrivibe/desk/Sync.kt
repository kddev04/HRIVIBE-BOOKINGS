package com.hrivibe.desk

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors

/**
 * Keeps the phone and the central list (Netlify /api/bookings) in step.
 * Push local changes first, then pull everything, including website enquiries.
 */
object Sync {
    private val exec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private val later = Runnable { app?.let { run(it, null) } }

    fun soon(ctx: Context) {
        app = ctx.applicationContext
        if (Prefs.token.isBlank()) return
        main.removeCallbacks(later)
        main.postDelayed(later, 3000)
    }

    fun run(ctx: Context, done: ((String) -> Unit)?) {
        app = ctx.applicationContext
        val base = Prefs.siteUrl.trim().trimEnd('/')
        val token = Prefs.token.trim()
        if (token.isBlank() || base.isBlank()) {
            done?.invoke("Add the site address and admin token first")
            return
        }
        exec.execute {
            val msg = try {
                var sent = 0
                for (id in Prefs.deleted) {
                    val res = http("$base/api/bookings/$id", token, "{}", override = "DELETE")
                    if (res.code != 404) check(res)
                    Prefs.deleted = Prefs.deleted - id
                }
                // test leads from the Setup buttons stay on the phone
                for (b in Store.all().filter { it.dirty && !it.isTest }) {
                    val body = b.toServerJson().toString()
                    var res = if (b.onServer) http("$base/api/bookings/${b.id}", token, body, override = "PATCH")
                    else http("$base/api/bookings", token, body)
                    if (res.code == 404 && b.onServer) res = http("$base/api/bookings", token, body)
                    check(res)
                    Store.markSynced(b.id, b.updatedAt)
                    sent++
                }
                val res = http("$base/api/bookings", token, null)
                check(res)
                val arr = JSONObject(res.body).getJSONArray("bookings")
                val arrived = Store.merge((0 until arr.length()).map { Booking.fromJson(arr.getJSONObject(it), true) })
                val recent = System.currentTimeMillis() - 3 * 86_400_000L
                arrived.filter { it.source == "website" && it.status == "new" }
                    .filter { (runCatching { java.time.Instant.parse(it.receivedAt).toEpochMilli() }.getOrNull() ?: 0L) > recent }
                    .forEach { b -> Notify.lead(ctx, b, "Website enquiry from ${b.title}",
                        listOf(Notify.digest(b), b["msg"].take(120)).filter { it.isNotBlank() }.joinToString("\n")) }
                val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
                "Synced at $time · ${arr.length()} in the central list" + if (sent > 0) " · $sent sent" else ""
            } catch (e: Exception) {
                "Sync failed: ${e.message ?: e.javaClass.simpleName}"
            }
            Prefs.syncStatus = msg
            main.post { done?.invoke(msg) }
        }
    }

    private class Res(val code: Int, val body: String)

    private fun check(r: Res) {
        when {
            r.code in 200..299 -> return
            r.code == 401 -> throw IOException("the admin token was rejected")
            r.code == 503 -> throw IOException("BOOKINGS_ADMIN_TOKEN isn't set in Netlify yet")
            else -> throw IOException("server answered ${r.code}")
        }
    }

    private fun http(url: String, token: String, body: String?, override: String? = null): Res {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = if (body == null) "GET" else "POST"
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Accept", "application/json")
            // HttpURLConnection can't send PATCH, so the function honours this header instead
            override?.let { c.setRequestProperty("X-HTTP-Method-Override", it) }
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            return Res(code, text)
        } finally {
            c.disconnect()
        }
    }
}
