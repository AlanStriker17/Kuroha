package org.koitharu.kotatsu.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.fonts.FontInfo
import org.koitharu.kotatsu.fonts.FontManager
import org.koitharu.kotatsu.settings.compose.BaseComposeSettingsFragment
import org.koitharu.kotatsu.settings.compose.KurohaTheme

@AndroidEntryPoint
class FontsSettingsFragment : BaseComposeSettingsFragment(R.string.fonts) {

    private lateinit var fontManager: FontManager

    private val openDocuments = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val imported = fontManager.importFonts(uris)
            if (imported.isEmpty() && uris.isNotEmpty()) {
                // Show error - handled in UI via state
            }
            refreshFonts()
        }
    }

    private var fonts by mutableStateOf(emptyList<FontInfo>())
    private var appliedPath by mutableStateOf<String?>(null)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val ctx = requireContext()
        fontManager = FontManager(ctx)
        refreshFonts()
        appliedPath = PreferenceManager.getDefaultSharedPreferences(ctx)
            .getString(AppSettings.KEY_FONT_PATH, null)

        return ComposeView(ctx).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                KurohaTheme {
                    FontsScreen(
                        fonts = fonts,
                        appliedPath = appliedPath,
                        onAddFont = {
                            openDocuments.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream"))
                        },
                        onApply = { font ->
                            appliedPath = font.file.absolutePath
                            PreferenceManager.getDefaultSharedPreferences(ctx)
                                .edit { putString(AppSettings.KEY_FONT_PATH, font.file.absolutePath) }
                        },
                        onDelete = { font ->
                            fontManager.deleteFont(font)
                            if (appliedPath == font.file.absolutePath) {
                                appliedPath = null
                                PreferenceManager.getDefaultSharedPreferences(ctx)
                                    .edit { remove(AppSettings.KEY_FONT_PATH) }
                            }
                            refreshFonts()
                        },
                        onReset = {
                            appliedPath = null
                            PreferenceManager.getDefaultSharedPreferences(ctx)
                                .edit { remove(AppSettings.KEY_FONT_PATH) }
                        },
                    )
                }
            }
        }
    }

    private fun refreshFonts() {
        fonts = fontManager.getFonts()
    }
}

@Composable
private fun FontsScreen(
    fonts: List<FontInfo>,
    appliedPath: String?,
    onAddFont: () -> Unit,
    onApply: (FontInfo) -> Unit,
    onDelete: (FontInfo) -> Unit,
    onReset: () -> Unit,
) {
    val appliedFont = fonts.find { it.file.absolutePath == appliedPath }

    LazyColumn(modifier = Modifier.padding(16.dp)) {
        item {
            Text("Currently applied", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            if (appliedFont != null) {
                Text(
                    "Aa The quick brown fox",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 22.sp,
                        fontFamily = FontFamily(appliedFont.typeface),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "${appliedFont.family} ${appliedFont.weight} ${appliedFont.styleName}",
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                Text("System default", style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAddFont) { Text("Add font") }
            Spacer(Modifier.height(16.dp))
        }
        items(fonts) { font ->
            FontRow(font, appliedPath == font.file.absolutePath, onApply, onDelete)
            Spacer(Modifier.height(8.dp))
        }
        item {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onReset) { Text("Reset to system default") }
        }
    }
}

@Composable
private fun FontRow(
    font: FontInfo,
    isApplied: Boolean,
    onApply: (FontInfo) -> Unit,
    onDelete: (FontInfo) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            "Aa The quick brown fox",
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 22.sp,
                fontFamily = FontFamily(font.typeface),
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "Aa The quick brown fox",
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 14.sp,
                fontFamily = FontFamily(font.typeface),
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${font.family} ${font.weight} ${font.styleName}",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            if (!isApplied) {
                Button(onClick = { onApply(font) }) { Text("Apply") }
            }
            IconButton(onClick = { onDelete(font) }) {
                Text("\u2715")
            }
        }
    }
}
