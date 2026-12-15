package com.devforge.ai

import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File

/** Saves the stack trace of any uncaught crash so the next launch can show it. */
object CrashLog {
    private fun file(c: Context) = File(c.filesDir, "last_crash.txt")

    fun install(app: Application) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val header = "DevForge AI 1.1.0 · ${Build.MANUFACTURER} ${Build.MODEL} · " +
                    "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ABI ${Build.SUPPORTED_ABIS.joinToString()}\n" +
                    "Thread: ${thread.name}\n\n"
                file(app).writeText(header + Log.getStackTraceString(error))
            } catch (ignored: Throwable) {
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(c: Context): String? =
        file(c).takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() }

    fun clear(c: Context) {
        file(c).delete()
    }
}

class DevForgeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
    }
}
