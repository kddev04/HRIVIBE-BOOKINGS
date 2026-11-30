package com.hrivibe.desk

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    private lateinit var p: SharedPreferences

    fun init(ctx: Context) {
        if (!::p.isInitialized) p = ctx.applicationContext.getSharedPreferences("desk", Context.MODE_PRIVATE)
    }

    private fun bool(k: String, d: Boolean) = p.getBoolean(k, d)
    private fun putBool(k: String, v: Boolean) = p.edit().putBoolean(k, v).apply()
    private fun str(k: String, d: String) = p.getString(k, null) ?: d
    private fun putStr(k: String, v: String) = p.edit().putString(k, v).apply()

    var autoWhatsApp: Boolean get() = bool("autoWa", true); set(v) = putBool("autoWa", v)
    var autoInstagram: Boolean get() = bool("autoIg", true); set(v) = putBool("autoIg", v)
    var watchGroups: Boolean get() = bool("groups", true); set(v) = putBool("groups", v)
    var watchEmail: Boolean get() = bool("email", true); set(v) = putBool("email", v)
    /** Names that count as Hritik being mentioned in a group, comma separated. */
    var myNames: String get() = str("names", "Hritik, HRIVIBE"); set(v) = putStr("names", v)
    var callBubble: Boolean get() = bool("bubble", true); set(v) = putBool("bubble", v)
    var listenSeconds: Int get() = p.getInt("listen", 30); set(v) = p.edit().putInt("listen", v).apply()
    var template: String get() = str("template", Replies.DEFAULT); set(v) = putStr("template", v)

    var siteUrl: String get() = str("site", "https://hrivibetest.netlify.app"); set(v) = putStr("site", v)
    var token: String get() = str("token", ""); set(v) = putStr("token", v)
    var syncStatus: String get() = str("syncStatus", ""); set(v) = putStr("syncStatus", v)

    var callActive: Boolean get() = bool("callActive", false); set(v) = putBool("callActive", v)
    var lastNumber: String get() = str("lastNumber", ""); set(v) = putStr("lastNumber", v)

    var simLastReply: String get() = str("simReply", ""); set(v) = putStr("simReply", v)

    /** Ids deleted on the phone that the central list still has to forget. */
    var deleted: Set<String>
        get() = p.getStringSet("deleted", emptySet())?.toSet() ?: emptySet()
        set(v) = p.edit().putStringSet("deleted", v).apply()

    fun repliedAt(key: String): Long = p.getLong("r:$key", 0L)
    fun markReplied(key: String) = p.edit().putLong("r:$key", System.currentTimeMillis()).apply()
}
