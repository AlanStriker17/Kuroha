package org.koitharu.kotatsu.debug

import android.content.Context
import android.util.Log
import org.koitharu.kotatsu.crash.CrashLogWriter
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object StartupTraceImpl {
    private var cachedOutput: CrashLogWriter.CrashOutput? = null
    private var cachedContext: Context? = null

    private fun output(context: Context): CrashLogWriter.CrashOutput? {
        if (cachedOutput != null) return cachedOutput
        val result = CrashLogWriter.attemptStorage(context, CrashLogWriter.STARTED_FILENAME_PREFIX)
        cachedOutput = (result as? CrashLogWriter.CrashStorageResult.Success)?.output
        cachedContext = context
        return cachedOutput
    }

    private fun append(context: Context, line: String) {
        Log.e("KurohaStartup", line)
        runCatching {
            val out = output(context) ?: return
            FileOutputStream((out as? Any)?.let { null } ?: null)
        }
        runCatching {
            val f = context.filesDir.resolve("kuroha-started-trace.txt")
            f.appendText(line + "\n")
        }
    }

    fun begin(context: Context, step: String) {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date())
        append(context, "$ts begin $step")
    }

    fun end(context: Context, step: String) {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date())
        append(context, "$ts end $step OK")
    }

    fun fail(context: Context, step: String, throwable: Throwable) {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date())
        append(context, "$ts end $step ${throwable::class.java.simpleName}: ${throwable.message}")
    }
}
