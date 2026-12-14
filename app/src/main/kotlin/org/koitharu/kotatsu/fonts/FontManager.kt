package org.koitharu.kotatsu.fonts

import android.content.Context
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontStyle
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import android.util.LruCache

class FontManager(private val context: Context) {

    private val fontsDir: File by lazy {
        File(context.filesDir, "fonts").apply { mkdirs() }
    }

    private val cache = LruCache<String, FontInfo>(3)

    fun getFonts(): List<FontInfo> {
        val files = fontsDir.listFiles()?.filter { it.isFile && (it.extension.equals("ttf", true) || it.extension.equals("otf", true)) } ?: emptyList()
        return files.mapNotNull { file ->
            cache.get(file.absolutePath) ?: parseFont(file)?.also { cache.put(file.absolutePath, it) }
        }.sortedBy { it.family }
    }

    fun importFonts(uris: List<Uri>): List<FontInfo> {
        val imported = mutableListOf<FontInfo>()
        val existing = getFonts()
        for (uri in uris) {
            if (fontsDir.listFiles()?.size ?: 0 >= MAX_FONTS) break
            try {
                val displayName = queryDisplayName(uri) ?: "font_${System.currentTimeMillis()}.ttf"
                val destFile = File(fontsDir, displayName)
                val fileSize = queryFileSize(uri)
                // Deduplicate by filename + size
                if (existing.any { it.file.name == displayName && it.file.length() == fileSize }) continue
                if (fileSize > MAX_FILE_SIZE) continue

                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output)
                    }
                }
                val info = parseFont(destFile)
                if (info != null) {
                    cache.put(destFile.absolutePath, info)
                    imported.add(info)
                } else {
                    destFile.delete()
                }
            } catch (e: Exception) {
                // Keep out of library, never crash
            }
        }
        return imported
    }

    fun deleteFont(font: FontInfo) {
        cache.remove(font.file.absolutePath)
        font.file.delete()
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
        val activePath = prefs.getString(org.koitharu.kotatsu.core.prefs.AppSettings.KEY_FONT_PATH, null)
        if (activePath == font.file.absolutePath) {
            prefs.edit().remove(org.koitharu.kotatsu.core.prefs.AppSettings.KEY_FONT_PATH).apply()
            AppFont.invalidate()
        }
    }

    fun getFontInfo(file: File): FontInfo? {
        return cache.get(file.absolutePath) ?: parseFont(file)?.also { cache.put(file.absolutePath, it) }
    }

    private fun parseFont(file: File): FontInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val font = Font.Builder(file).build()
                val style = font.style
                val weight = style.weight
                val italic = style.slant == FontStyle.FONT_SLANT_ITALIC
                val family = file.nameWithoutExtension
                val typeface = Typeface.createFromFile(file)
                FontInfo(file, family, weight, italic, typeface)
            } else {
                val typeface = Typeface.createFromFile(file)
                FontInfo(file, file.nameWithoutExtension, 400, false, typeface)
            }
        }.getOrNull()
    }

    private fun queryDisplayName(uri: Uri): String? {
        val raw = try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        } catch (e: Exception) {
            null
        }
        if (raw == null) return null
        var name = raw.replace("\\", "/").substringAfterLast("/")
        name = name.replace("..", "")
        name = name.replace(Regex("[/\\\\]"), "")
        if (name.isBlank()) name = "font_${System.currentTimeMillis()}.ttf"
        return name
    }

    private fun queryFileSize(uri: Uri): Long {
        return try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0) cursor.getLong(idx) else 0L
        } else 0L
    } ?: 0L
    } catch (e: Exception) {
        0L
    }
    }

    companion object {
        const val MAX_FILE_SIZE = 5 * 1024 * 1024L // 5 MB
        const val MAX_FONTS = 20
    }
}
