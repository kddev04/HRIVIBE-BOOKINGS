package com.hrivibe.desk

import android.app.Application
import android.content.Context

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        ensure(this)
    }

    companion object {
        @Volatile private var ready = false

        fun ensure(ctx: Context) {
            if (ready) return
            synchronized(this) {
                if (ready) return
                Prefs.init(ctx)
                Store.init(ctx)
                Notify.channels(ctx)
                ready = true
            }
        }
    }
}
