package dev.leonlatsch.photok.other

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import dev.leonlatsch.photok.BuildConfig
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Base64
import java.util.Date

/**
 * Keeps local diagnostics for fatal JVM crashes and Android-recorded process exits.
 * Reports stay on-device until the user explicitly deletes them.
 */
object CrashReporter {

    data class CrashReport(
        val id: String,
        val title: String,
        val timestamp: Long,
        val content: String,
    )

    private const val LEGACY_FILE_NAME = "last_crash.txt"
    private const val REPORT_DIRECTORY = "crash-reports"
    private const val PREFERENCES_NAME = "moment_crash_reporter"
    private const val LAST_EXIT_TIMESTAMP_KEY = "last_processed_exit_timestamp"
    private const val LEGACY_REPORT_ID = "legacy:last_crash.txt"
    private const val MAX_REPORTS = 10
    private const val MAX_REPORT_CHARS = 120_000
    private const val MAX_TRACE_BYTES = 48 * 1024
    private const val MAX_EXIT_HISTORY = 10

    @Volatile
    private var installed = false

    @Synchronized
    fun install(context: Context) {
        if (installed) return

        val appContext = context.applicationContext
        capturePreviousProcessExit(appContext)

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            // Vitro 0.1.0 can throw from its isolated colour-sampling thread after an
            // ImageReader buffer has closed. That worker is non-essential to app operation.
            if (thread.name == "VitroTone" && throwable is IllegalStateException) {
                Timber.e(throwable, "Ignored isolated Vitro tone-capture failure")
                return@setDefaultUncaughtExceptionHandler
            }

            runCatching {
                val timestamp = System.currentTimeMillis()
                saveReport(
                    context = appContext,
                    report = buildJvmCrashReport(appContext, thread, throwable, timestamp),
                    timestamp = timestamp,
                )
            }.onFailure { error ->
                Timber.e(error, "Could not persist Moment crash report")
            }

            // Preserve Android's normal fatal-crash handling and process termination.
            previousHandler?.uncaughtException(thread, throwable)
        }
        installed = true
    }

    /** Returns all locally retained reports, newest first. */
    fun reports(context: Context): List<CrashReport> {
        val appContext = context.applicationContext
        val result = mutableListOf<CrashReport>()
        val directory = reportDirectory(appContext)

        directory.listFiles()
            ?.asSequence()
            ?.filter { it.isFile && it.extension.equals("txt", ignoreCase = true) }
            ?.forEach { file ->
                runCatching {
                    val content = file.readText().take(MAX_REPORT_CHARS)
                    result += CrashReport(
                        id = file.name,
                        title = reportTitle(content),
                        timestamp = file.lastModified(),
                        content = content,
                    )
                }.onFailure { error ->
                    Timber.w(error, "Could not read saved crash report: " + file.name)
                }
            }

        // Preserve reports created by earlier versions of Moment.
        val legacyFile = File(appContext.filesDir, LEGACY_FILE_NAME)
        if (legacyFile.isFile) {
            runCatching {
                val content = legacyFile.readText().take(MAX_REPORT_CHARS)
                result += CrashReport(
                    id = LEGACY_REPORT_ID,
                    title = reportTitle(content),
                    timestamp = legacyFile.lastModified(),
                    content = content,
                )
            }.onFailure { error ->
                Timber.w(error, "Could not read legacy crash report")
            }
        }

        return result.sortedByDescending { it.timestamp }
    }

    /** Backwards-compatible accessor for callers that only need the newest report. */
    fun pending(context: Context): String? = reports(context).firstOrNull()?.content

    fun delete(context: Context, reportId: String) {
        val appContext = context.applicationContext
        if (reportId == LEGACY_REPORT_ID) {
            runCatching { File(appContext.filesDir, LEGACY_FILE_NAME).delete() }
            return
        }

        if (File(reportId).name != reportId) return
        runCatching { File(reportDirectory(appContext), reportId).delete() }
    }

    /** Explicitly deletes every retained report. Never called automatically on dialog dismissal. */
    fun clear(context: Context) {
        reports(context).forEach { delete(context, it.id) }
    }

    private fun capturePreviousProcessExit(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return

        runCatching {
            val activityManager = context.getSystemService(ActivityManager::class.java) ?: return
            val history = activityManager.getHistoricalProcessExitReasons(
                context.packageName,
                0,
                MAX_EXIT_HISTORY,
            ).filter { info ->
                info.processName == context.packageName ||
                    info.processName.startsWith(context.packageName + ":")
            }

            val newestTimestamp = history.maxOfOrNull { it.timestamp } ?: return
            val preferences = context.getSharedPreferences(
                PREFERENCES_NAME,
                Context.MODE_PRIVATE,
            )
            val lastProcessedTimestamp = preferences.getLong(LAST_EXIT_TIMESTAMP_KEY, 0L)
            if (newestTimestamp <= lastProcessedTimestamp) return

            val unseen = history.filter { it.timestamp > lastProcessedTimestamp }
            val candidate = if (lastProcessedTimestamp == 0L) {
                history.maxByOrNull { it.timestamp }?.takeIf { isReportableExit(it.reason) }
            } else {
                unseen.filter { isReportableExit(it.reason) }.maxByOrNull { it.timestamp }
            }

            // Advance the marker even for normal exits so old historical events are not
            // rediscovered on every launch.
            preferences.edit().putLong(LAST_EXIT_TIMESTAMP_KEY, newestTimestamp).apply()

            candidate ?: return
            if (hasReportForExit(context, candidate.timestamp)) return

            saveReport(
                context = context,
                report = buildSystemExitReport(context, candidate),
                timestamp = candidate.timestamp,
            )
        }.onFailure { error ->
            Timber.w(error, "Could not inspect Android process-exit history")
        }
    }

    private fun isReportableExit(reason: Int): Boolean = when (reason) {
        ApplicationExitInfo.REASON_ANR,
        ApplicationExitInfo.REASON_CRASH,
        ApplicationExitInfo.REASON_CRASH_NATIVE,
        ApplicationExitInfo.REASON_LOW_MEMORY,
        ApplicationExitInfo.REASON_SIGNALED,
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> true
        else -> false
    }

    private fun hasReportForExit(context: Context, timestamp: Long): Boolean {
        return reports(context).any { report ->
            kotlin.math.abs(report.timestamp - timestamp) <= 60_000L
        }
    }

    private fun buildJvmCrashReport(
        context: Context,
        thread: Thread,
        throwable: Throwable,
        timestamp: Long,
    ): String {
        val stackTrace = StringWriter().also { writer ->
            PrintWriter(writer).use { printer -> throwable.printStackTrace(printer) }
        }.toString().take(MAX_REPORT_CHARS / 2)

        return buildString {
            appendLine("MOMENT CRASH REPORT")
            appendLine("Category: JVM uncaught exception")
            appendLine("Timestamp (UTC): " + Date(timestamp).toInstant())
            appendLine("Process: " + Application.getProcessName())
            appendLine("Thread: " + thread.name + " (id=" + thread.id + ")")
            appendLine("Exception: " + throwable.javaClass.name)
            appendLine("Message: " + (throwable.message ?: "(no exception message)"))
            appendLine()
            append(appendDeviceAndAppDetails(context))
            appendLine()
            appendLine("COMPLETE STACK TRACE")
            appendLine(stackTrace)
        }.take(MAX_REPORT_CHARS)
    }

    private fun buildSystemExitReport(
        context: Context,
        exitInfo: ApplicationExitInfo,
    ): String {
        val trace = runCatching {
            exitInfo.traceInputStream?.use { input ->
                if (exitInfo.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) {
                    input.readBase64Limited(MAX_TRACE_BYTES)
                } else {
                    input.readUtf8Limited(MAX_TRACE_BYTES)
                }
            }
        }.getOrNull()

        val category = reasonLabel(exitInfo.reason)
        val likelyCause = when (exitInfo.reason) {
            ApplicationExitInfo.REASON_ANR ->
                "Android detected that the app did not respond in time. The trace below may identify the blocked thread."
            ApplicationExitInfo.REASON_CRASH_NATIVE ->
                "A native component crashed. Check the native tombstone or trace below for the failing library and stack."
            ApplicationExitInfo.REASON_LOW_MEMORY ->
                "Android terminated the process while reclaiming memory. This exit record does not guarantee a Java stack trace."
            ApplicationExitInfo.REASON_SIGNALED ->
                "The process was terminated by an operating-system signal. The exit status below may identify the signal."
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE ->
                "Android terminated the process after detecting excessive resource use."
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE ->
                "The process failed during initialization before normal app operation."
            ApplicationExitInfo.REASON_DEPENDENCY_DIED ->
                "A process dependency died and Android terminated this app process."
            else ->
                "Android recorded an abnormal process exit. Review the exit metadata and trace below."
        }

        return buildString {
            appendLine("MOMENT PROCESS EXIT REPORT")
            appendLine("Category: " + category)
            appendLine("Timestamp (UTC): " + Date(exitInfo.timestamp).toInstant())
            appendLine("Process: " + exitInfo.processName)
            appendLine("Exit reason code: " + exitInfo.reason)
            appendLine("Exit status / signal: " + exitInfo.status)
            appendLine("Importance: " + exitInfo.importance)
            appendLine("Peak memory (PSS): " + exitInfo.pss + " KB")
            appendLine("Peak memory (RSS): " + exitInfo.rss + " KB")
            appendLine("Android description: " + (exitInfo.description ?: "(not provided)"))
            appendLine()
            appendLine("LIKELY INTERPRETATION")
            appendLine(likelyCause)
            appendLine()
            append(appendDeviceAndAppDetails(context))
            appendLine()
            appendLine("ANDROID TRACE")
            if (trace.isNullOrBlank()) {
                appendLine("Android did not expose a trace for this process exit.")
            } else {
                if (exitInfo.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) {
                    appendLine("Format: Base64-encoded Android native tombstone protobuf.")
                }
                appendLine(trace)
            }
        }.take(MAX_REPORT_CHARS)
    }

    private fun appendDeviceAndAppDetails(context: Context): String = buildString {
        val runtime = Runtime.getRuntime()
        appendLine("APP AND DEVICE DETAILS")
        appendLine("App: " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")")
        appendLine("Package: " + context.packageName)
        appendLine("Build type: " + (if (BuildConfig.DEBUG) "debug" else "release"))
        appendLine("Device: " + Build.MANUFACTURER + " " + Build.MODEL)
        appendLine("Brand / device: " + Build.BRAND + " / " + Build.DEVICE)
        appendLine("Android: " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")")
        appendLine("Security patch: " + Build.VERSION.SECURITY_PATCH)
        appendLine("Build fingerprint: " + Build.FINGERPRINT)
        appendLine(
            "Heap used / allocated / maximum: " +
                (runtime.totalMemory() - runtime.freeMemory()) / 1_048_576 + " / " +
                runtime.totalMemory() / 1_048_576 + " / " +
                runtime.maxMemory() / 1_048_576 + " MB",
        )
        appendLine("Available processors: " + runtime.availableProcessors())
    }

    private fun reasonLabel(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_ANR -> "ANR (Application Not Responding)"
        ApplicationExitInfo.REASON_CRASH -> "Java/Kotlin process crash"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native process crash"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "System low-memory termination"
        ApplicationExitInfo.REASON_SIGNALED -> "Process terminated by signal"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "Process initialization failure"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Excessive resource usage"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "Process dependency died"
        else -> "Abnormal process exit"
    }

    private fun saveReport(context: Context, report: String, timestamp: Long) {
        val directory = reportDirectory(context)
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("Could not create crash report directory")
        }

        val fileName = "crash-" + timestamp + "-" + System.nanoTime() + ".txt"
        val destination = File(directory, fileName)
        val temporary = File(directory, fileName + ".tmp")
        val bytes = report.take(MAX_REPORT_CHARS).toByteArray(Charsets.UTF_8)

        FileOutputStream(temporary).use { stream ->
            stream.write(bytes)
            stream.fd.sync()
        }

        if (!temporary.renameTo(destination)) {
            FileOutputStream(destination).use { stream ->
                stream.write(bytes)
                stream.fd.sync()
            }
            temporary.delete()
        }

        if (timestamp > 0L) destination.setLastModified(timestamp)
        trimReportHistory(directory)
    }

    private fun trimReportHistory(directory: File) {
        directory.listFiles()
            ?.filter { it.isFile && it.name.startsWith("crash-") && it.extension == "txt" }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(MAX_REPORTS)
            ?.forEach { it.delete() }
    }

    private fun reportDirectory(context: Context): File =
        File(context.noBackupFilesDir, REPORT_DIRECTORY)

    private fun reportTitle(content: String): String {
        return content.lineSequence()
            .firstOrNull { it.startsWith("Category: ") }
            ?.substringAfter("Category: ")
            ?.takeIf { it.isNotBlank() }
            ?: "Previous app crash"
    }

    private fun InputStream.readUtf8Limited(maxBytes: Int): String {
        val bytes = readLimitedBytes(maxBytes)
        val text = String(bytes, Charsets.UTF_8)
        return if (bytes.size >= maxBytes) {
            text + "\n[Trace truncated at " + maxBytes + " bytes.]"
        } else {
            text
        }
    }

    private fun InputStream.readBase64Limited(maxBytes: Int): String {
        val bytes = readLimitedBytes(maxBytes)
        val encoded = Base64.getEncoder().encodeToString(bytes)
        return if (bytes.size >= maxBytes) {
            encoded + "\n[Binary trace truncated at " + maxBytes + " bytes.]"
        } else {
            encoded
        }
    }

    private fun InputStream.readLimitedBytes(maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(4 * 1024)
        while (output.size() < maxBytes) {
            val count = read(buffer, 0, minOf(buffer.size, maxBytes - output.size()))
            if (count <= 0) break
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }
}
