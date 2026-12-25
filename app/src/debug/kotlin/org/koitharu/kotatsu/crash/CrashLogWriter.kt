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
    internal const val STARTED_FILENAME_PREFIX = "kuroha-started-"
    private const val FILENAME_SUFFIX = ".txt"
    private const val CRASH_DIR_NAME = "crash"

    internal sealed class CrashStorageResult {
        data class Success(
            val output: CrashOutput,
            val target: String
        ) : CrashStorageResult()
        data class Failure(
            val failures: List<TargetFailure>
        ) : CrashStorageResult() {
            data class TargetFailure(val target: String, val exception: Throwable)
        }
    }

    internal sealed interface CrashOutput {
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
            val result = attemptStorage(context, FILENAME_PREFIX)
            if (result is CrashStorageResult.Success) {
                result.output.write(report, context)
            }
        }.onFailure {
            // Swallow all errors: the crash logger must never cause a second crash.
        }
    }

    internal fun attemptStorage(context: Context, prefix: String): CrashStorageResult {
        val filename = prefix +
            SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date()) +
            FILENAME_SUFFIX
        val failures = mutableListOf<CrashStorageResult.Failure.TargetFailure>()

        val mediaStoreResult = runCatching { tryMediaStoreDownloads(context, filename) }
        if (mediaStoreResult.isSuccess) {
            mediaStoreResult.getOrNull()?.let {
                return CrashStorageResult.Success(it, "MediaStore")
            }
        } else {
            mediaStoreResult.exceptionOrNull()?.let {
                failures.add(CrashStorageResult.Failure.TargetFailure("MediaStore", it))
            }
        }

        val legacyResult = runCatching { tryLegacyExternalStorage(filename) }
        if (legacyResult.isSuccess) {
            legacyResult.getOrNull()?.let {
                return CrashStorageResult.Success(it, "legacy")
            }
        } else {
            legacyResult.exceptionOrNull()?.let {
                failures.add(CrashStorageResult.Failure.TargetFailure("legacy", it))
            }
        }

        val externalFilesResult = runCatching { tryExternalFilesDir(context, filename) }
        if (externalFilesResult.isSuccess) {
            externalFilesResult.getOrNull()?.let {
                return CrashStorageResult.Success(it, "external files")
            }
        } else {
            externalFilesResult.exceptionOrNull()?.let {
                failures.add(CrashStorageResult.Failure.TargetFailure("external files", it))
            }
        }

        val internalFilesResult = runCatching { tryInternalFilesDir(context, filename) }
        if (internalFilesResult.isSuccess) {
            internalFilesResult.getOrNull()?.let {
                return CrashStorageResult.Success(it, "internal files")
            }
        } else {
            internalFilesResult.exceptionOrNull()?.let {
                failures.add(CrashStorageResult.Failure.TargetFailure("internal files", it))
            }
        }

        return CrashStorageResult.Failure(failures)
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

    private fun tryMediaStoreDownloads(context: Context, filename: String): CrashOutput? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, filename)
            put(MediaStore.Downloads.RELATIVE_PATH, "Download/Kuroha")
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        return uri?.let { UriOutput(it) }
    }

    private fun tryLegacyExternalStorage(filename: String): CrashOutput? {
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.P) return null
        val root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val crashDir = File(root, "Kuroha")
        crashDir.mkdirs()
        return FileOutput(File(crashDir, filename))
    }

    private fun tryExternalFilesDir(context: Context, filename: String): CrashOutput? {
        val root = context.getExternalFilesDir(null) ?: return null
        val crashDir = File(root, CRASH_DIR_NAME)
        crashDir.mkdirs()
        return FileOutput(File(crashDir, filename))
    }

    private fun tryInternalFilesDir(context: Context, filename: String): CrashOutput? {
        val root = context.filesDir
        val crashDir = File(root, CRASH_DIR_NAME)
        crashDir.mkdirs()
        return FileOutput(File(crashDir, filename))
    }
}
