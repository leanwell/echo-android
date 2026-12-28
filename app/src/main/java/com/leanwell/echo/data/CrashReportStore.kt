package com.leanwell.echo.data

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class CrashReport(
    val fileName: String,
    val timestampMs: Long,
    val source: String,
    val summary: String,
    val content: String,
)

object CrashReportStore {
    private const val DIR_NAME = "crash_reports"
    private const val MAX_REPORTS = 15
    private const val TAG = "CrashReportStore"

    @Volatile
    private var installed = false

    fun reportsDir(context: Context): File =
        File(context.applicationContext.filesDir, DIR_NAME).apply { mkdirs() }

    fun installUncaughtExceptionHandler(context: Context) {
        if (installed) return
        synchronized(this) {
            if (installed) return
            installed = true
            val appContext = context.applicationContext
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    saveKotlinCrash(appContext, thread, throwable)
                } catch (err: Throwable) {
                    Log.e(TAG, "Failed to save crash report", err)
                } finally {
                    previousHandler?.uncaughtException(thread, throwable)
                }
            }
        }
    }

    private fun saveKotlinCrash(context: Context, thread: Thread, throwable: Throwable) {
        val now = System.currentTimeMillis()
        val stack = StringWriter().also { sw ->
            PrintWriter(sw).use { pw -> throwable.printStackTrace(pw) }
        }.toString()
        val summary = buildString {
            append(throwable::class.java.simpleName.ifBlank { "Throwable" })
            val msg = throwable.message?.trim()
            if (!msg.isNullOrBlank()) {
                append(": ")
                append(msg.lineSequence().first().take(180))
            }
        }
        val pkgInfo = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()
        val versionName = pkgInfo?.versionName ?: "unknown"
        val versionCode = pkgInfo?.longVersionCode ?: -1L
        val isoTime = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date(now))
        val abis = Build.SUPPORTED_ABIS.joinToString(", ")

        val content = buildString {
            appendLine("Source: Kotlin")
            appendLine("Time: $isoTime")
            appendLine("Summary: $summary")
            appendLine("App: ${context.packageName} $versionName ($versionCode)")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("ABIs: $abis")
            appendLine("Thread: ${thread.name}")
            appendLine()
            append(stack.trimEnd())
            appendLine()
        }

        val dir = reportsDir(context)
        val file = File(dir, "kotlin-$now.txt")
        file.writeText(content)
        pruneOldReports(dir)
    }

    fun listReports(context: Context): List<CrashReport> {
        val dir = reportsDir(context)
        val files = dir.listFiles { f -> f.isFile && f.extension.equals("txt", ignoreCase = true) }
            ?: return emptyList()
        return files
            .sortedByDescending { it.lastModified() }
            .mapNotNull { file ->
                runCatching {
                    val content = file.readText()
                    val lines = content.lineSequence().take(12).toList()
                    val source = lines.firstOrNull { it.startsWith("Source:") }
                        ?.substringAfter("Source:")?.trim()
                        ?: if (file.name.startsWith("rust-")) "Rust" else "Kotlin"
                    val summary = lines.firstOrNull { it.startsWith("Summary:") }
                        ?.substringAfter("Summary:")?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?: lines.firstOrNull { it.isNotBlank() }?.take(120)
                        ?: file.name
                    val tsFromName = file.nameWithoutExtension
                        .substringAfterLast('-')
                        .toLongOrNull()
                        ?: file.lastModified()
                    CrashReport(
                        fileName = file.name,
                        timestampMs = tsFromName,
                        source = source,
                        summary = summary,
                        content = content,
                    )
                }.getOrNull()
            }
    }

    fun deleteReport(context: Context, fileName: String) {
        val safeName = File(fileName).name
        File(reportsDir(context), safeName).delete()
    }

    fun clearAll(context: Context) {
        val dir = reportsDir(context)
        dir.listFiles { f -> f.isFile && f.extension.equals("txt", ignoreCase = true) }
            ?.forEach { it.delete() }
    }

    private fun pruneOldReports(dir: File) {
        val files = dir.listFiles { f -> f.isFile && f.extension.equals("txt", ignoreCase = true) }
            ?: return
        if (files.size <= MAX_REPORTS) return
        files
            .sortedByDescending { it.lastModified() }
            .drop(MAX_REPORTS)
            .forEach { it.delete() }
    }
}
