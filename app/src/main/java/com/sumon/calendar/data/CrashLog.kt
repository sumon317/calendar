package com.sumon.calendar.data

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import com.sumon.calendar.BuildConfig
import com.sumon.calendar.data.settings.AppSettings
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant

/**
 * Opt-in, local-only crash logging. Nothing ever leaves the device unless the
 * user shares the log file from Settings — the app has no INTERNET permission.
 */
object CrashLog {

    private const val MAX_LOGS = 10
    private const val HEADER = "calendar crash log\n"

    fun directory(context: Context): File = File(context.filesDir, "crash").apply { mkdirs() }

    fun logs(context: Context): List<File> =
        directory(context).listFiles()?.filter { it.extension == "txt" }?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    fun latest(context: Context): File? = logs(context).firstOrNull()

    fun enabled(context: Context): Boolean = AppSettings(context).crashLogEnabled

    fun clear(context: Context) {
        logs(context).forEach { it.delete() }
    }

    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                if (enabled(context)) {
                    write(context, thread, throwable)
                }
            } catch (_: Exception) {
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun write(context: Context, thread: Thread, throwable: Throwable) {
        val dir = directory(context)
        // Keep only the newest logs.
        logs(context).drop(MAX_LOGS - 1).forEach { it.delete() }

        val stack = StringWriter().also { throwable.printStackTrace(PrintWriter(it)) }.toString()
        val file = File(dir, "crash-${System.currentTimeMillis()}.txt")
        file.writeText(
            buildString {
                append(HEADER)
                appendLine("time: ${Instant.now()}")
                appendLine("app: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine("android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine("device: ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine("thread: ${thread.name}")
                appendLine()
                append(stack)
            },
        )
    }

    /** An ACTION_SEND intent carrying the newest log, or null when there is none. */
    fun shareIntent(context: Context): Intent? = latest(context)?.let { shareIntent(context, it) }

    /** An ACTION_SEND intent carrying one log file. */
    fun shareIntent(context: Context, file: File): Intent? {
        val file = latest(context) ?: return null
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.files",
            file,
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
