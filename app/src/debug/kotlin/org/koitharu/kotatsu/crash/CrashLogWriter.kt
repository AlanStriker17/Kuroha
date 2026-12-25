package org.koitharu.kotatsu.crash

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CrashLogWriter {

    private const val FILENAME_PREFIX = "kuroha-crash-"
    private const val FILENAME_SUFFIX = ".txt"
    private const val CRASH_DIR_NAME = "crash"

    private sealed interface CrashOutput {
        fun write(report: String, context: Context)
    }

    private data class FileOutput(val file: File) : CrashOutput {
        override fun write(report: String, context: Context) {
            file.parentFile.mkdirs()
            FileOutputStream(file).use { os ->
                os.write(report.toByteArray(StandardCharsets.UTF_8))
            }
        }
    }

    private data class UriOutput(val uri: Uri) : CrashOutput {
        override fun write(report: String, context: Context) {
            context.contentResolver.openOutputStream(uri)?.use { os ->
                os.write(report.toByteArray(StandardCharsets.UTF_8))
            }
        }
    }

    fun install(context: Context, previousHandler: Thread.UncaughtExceptionHandler?) {
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            writeReport(context, thread, throwable)
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    private fun writeReport(context: Context, thread: Thread?, throwable: Throwable) {
        val report = buildReport(context, thread, throwable)
        runCatching {
            val output = selectOutput(context) ?: return@runCatching
            output.write(report, context)
        }.onFailure {
            // Swallow all errors: the crash logger must never cause a second crash.
        }
    }

    private fun buildReport(context: Context, thread: Thread?, throwable: Throwable): String {
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        throwable.printStackTrace(pw)

        val appLabel = try {
            context.applicationContext.packageManager
                .getPackageInfo(context.applicationContext.packageName, 0)
                .applicationInfo
                ?.loadLabel(context.applicationContext.packageManager)
                ?.toString()
                ?: context.applicationContext.packageName
        } catch (e: Exception) {
            context.applicationContext.packageName
        }
        val appClass = context.applicationContext::class.java.name

        return StringBuilder()
            .append("=== Kuroha Crash Report ===\n")
            .append("Timestamp: ")
            .append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date()))
            .append("\n")
            .append("Thread: ").append(thread?.name ?: "unknown").append("\n")
            .append("Application class: ").append(appClass).append("\n")
            .append("Application label: ").append(appLabel).append("\n")
            .append("Android version: ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
            .append("Manufacturer: ").append(Build.MANUFACTURER).append("\n")
            .append("Model: ").append(Build.MODEL).append("\n")
            .append("\n--- Stack trace ---\n")
            .append(sw.toString())
            .append("\n=== End of crash report ===\n")
            .toString()
    }

    private fun selectOutput(context: Context): CrashOutput? {
        val filename = FILENAME_PREFIX +
            SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date()) +
            FILENAME_SUFFIX

        var output = tryMediaStoreDownloads(context, filename)
        if (output == null) {
            output = tryLegacyExternalStorage(filename)
        }
        if (output == null) {
            output = tryExternalFilesDir(context, filename)
        }
        if (output == null) {
            output = tryInternalFilesDir(context, filename)
        }
        return output
    }

    private fun tryMediaStoreDownloads(context: Context, filename: String): CrashOutput? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, filename)
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/Kuroha")
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            uri?.let { UriOutput(it) }
        }.getOrNull()
    }

    private fun tryLegacyExternalStorage(filename: String): CrashOutput? {
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.P) return null
        return runCatching {
            val root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val crashDir = File(root, "Kuroha")
            crashDir.mkdirs()
            FileOutput(File(crashDir, filename))
        }.getOrNull()
    }

    private fun tryExternalFilesDir(context: Context, filename: String): CrashOutput? {
        return runCatching {
            val root = context.getExternalFilesDir(null) ?: return@runCatching null
            val crashDir = File(root, CRASH_DIR_NAME)
            crashDir.mkdirs()
            FileOutput(File(crashDir, filename))
        }.getOrNull()
    }

    private fun tryInternalFilesDir(context: Context, filename: String): CrashOutput? {
        return runCatching {
            val root = context.filesDir
            val crashDir = File(root, CRASH_DIR_NAME)
            crashDir.mkdirs()
            FileOutput(File(crashDir, filename))
        }.getOrNull()
    }
}
