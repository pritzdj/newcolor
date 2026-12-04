package com.pritz.proprompter

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import com.pritz.proprompter.data.Prefs
import com.pritz.proprompter.data.ScriptRepository

class ProPrompterApp : Application() {
    override fun onCreate() {
        super.onCreate()
        App.init(this)
    }
}

object App {
    lateinit var prefs: Prefs
        private set
    lateinit var scripts: ScriptRepository
        private set

    fun init(ctx: Context) {
        prefs = Prefs(ctx)
        scripts = ScriptRepository(ctx)
    }
}

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
