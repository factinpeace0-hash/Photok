package dev.leonlatsch.photok.other

import android.content.Context
import android.os.Build
import android.util.Log
import dev.leonlatsch.photok.BuildConfig
import java.io.File
import java.util.Date

/**
 * Saves the stack trace of an uncaught crash to a small file so it can be shown (and shared)
 * on the next app start. Useful when no Logcat / Android Studio is available.
 */
object CrashReporter {

    private const val FILE_NAME = "last_crash.txt"

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            // Likely library bug: Vitro 0.1.0 reads a closed ImageReader buffer on its own
            // "VitroTone" background thread ("buffer is inaccessible"). That thread only
            // computes the adaptive glass content colour, so losing it must not kill the app.
            if (thread.name == "VitroTone" && throwable is IllegalStateException) {
                Log.e("CrashReporter", "Swallowed Vitro tone-capture crash", throwable)
                return@setDefaultUncaughtExceptionHandler
            }
            runCatching {
                val runtime = Runtime.getRuntime()
                val report = buildString {
                    appendLine("Time: ${Date()}")
                    appendLine("Thread: ${thread.name}")
                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                    appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) debug=${BuildConfig.DEBUG}")
                    appendLine("Heap MB used/max: ${(runtime.totalMemory() - runtime.freeMemory()) / 1048576} / ${runtime.maxMemory() / 1048576}")
                    appendLine()
                    appendLine(Log.getStackTraceString(throwable))
                }
                File(appContext.filesDir, FILE_NAME).writeText(report)
            }
            // Always hand over to the previous handler so normal crash behaviour is unchanged.
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    /** Returns the saved crash report, or null if the last run did not crash. */
    fun pending(context: Context): String? {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (!file.exists()) return null
        return runCatching { file.readText() }.getOrNull()
    }

    fun clear(context: Context) {
        runCatching { File(context.applicationContext.filesDir, FILE_NAME).delete() }
    }
}
