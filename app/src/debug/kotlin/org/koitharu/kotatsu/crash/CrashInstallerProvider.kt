package org.koitharu.kotatsu.crash

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri

class CrashInstallerProvider : ContentProvider() {

    override fun onCreate(): Boolean {
        val context = context ?: return false
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        // Only install if not already installed (e.g. by a previous provider invocation).
        if (previousHandler !is CrashLogWriter) {
            CrashLogWriter.install(context, previousHandler)
        }
        return true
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
