package org.koitharu.kotatsu.crash

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CrashInstallerProvider : ContentProvider() {

    override fun onCreate(): Boolean {
        val context = context ?: return false
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        // Only install if not already installed (e.g. by a previous provider invocation).
        if (previousHandler !is CrashLogWriter) {
            CrashLogWriter.install(context, previousHandler)
        }

        writeStartedFile(context)
        return true
    }

    private fun writeStartedFile(context: Context) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date())
        val processName = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Application.getProcessName()
            } else {
                File("/proc/self/cmdline").readText().trim('\u0000', ' ')
            }
        }.getOrNull() ?: "unknown"
        val appClass = context.applicationContext::class.java.name

        val startedContent = StringBuilder()
            .append("=== Kuroha Crash Logger Started ===\n")
            .append("Time: ").append(timestamp).append("\n")
            .append("Process: ").append(processName).append("\n")
            .append("Application class: ").append(appClass).append("\n")
            .append("\n")

        val result = CrashLogWriter.attemptStorage(context, CrashLogWriter.STARTED_FILENAME_PREFIX)
        when (result) {
            is CrashLogWriter.CrashStorageResult.Success -> {
                Log.e("KurohaCrash", "Storage target available: ${result.target}")
                startedContent.append("Storage target: ").append(result.target).append("\n")
                try {
                    result.output.write(startedContent.toString(), context)
                    Log.e("KurohaCrash", "Started file written to ${result.target}")
                } catch (e: Exception) {
                    Log.e("KurohaCrash", "Failed to write started file to ${result.target}: ${e.message}")
                    writeErrorFile(context, e)
                }
            }
            is CrashLogWriter.CrashStorageResult.Failure -> {
                val lastException = result.failures.lastOrNull()?.exception
                val message = lastException?.message ?: "All storage targets failed with no exception details"
                Log.e("KurohaCrash", "All storage targets failed: $message")
                startedContent.append("Storage target: NONE (all failed)\n")
                writeErrorFile(context, lastException ?: RuntimeException(message))
            }
        }
    }

    private fun writeErrorFile(context: Context, exception: Throwable) {
        runCatching {
            val errorFile = File(context.filesDir, "crash-logger-error.txt")
            errorFile.parentFile.mkdirs()
            val message = StringBuilder()
                .append("Crash logger storage error\n")
                .append("Time: ").append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date())).append("\n")
                .append("Exception: ").append(exception.message ?: "unknown").append("\n")
                .append("Stack trace:\n")
            val sw = java.io.StringWriter()
            val pw = java.io.PrintWriter(sw)
            exception.printStackTrace(pw)
            message.append(sw.toString())
            FileOutputStream(errorFile).use { os ->
                os.write(message.toString().toByteArray(java.nio.charset.StandardCharsets.UTF_8))
            }
            Log.e("KurohaCrash", "Error file written to filesDir/crash-logger-error.txt")
        }.onFailure {
            Log.e("KurohaCrash", "Failed to write error file: ${it.message}")
        }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortBy: String?): Cursor? {
        return null
    }

    override fun getType(uri: Uri): String? {
        return null
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        return null
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        return 0
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?,
                        selectionArgs: Array<out String>?): Int {
        return 0
    }

    companion object {
        const val AUTHORITY = "org.koitharu.kotatsu.debug.crash"
    }
}
