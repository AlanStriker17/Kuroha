package org.koitharu.kotatsu.fonts

import android.graphics.Typeface
import java.io.File

data class FontInfo(
    val file: File,
    val family: String,
    val weight: Int,
    val italic: Boolean,
    val typeface: Typeface,
) {
    val styleName: String
        get() = when {
            italic -> "Italic"
            weight >= 700 -> "Bold"
            else -> "Regular"
        }
}
