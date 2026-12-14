package org.koitharu.kotatsu.settings.addons

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.novel.LocalEpubImporter
import org.koitharu.kotatsu.settings.compose.BaseComposeSettingsFragment
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import org.koitharu.kotatsu.settings.compose.SettingsScaffold
import java.io.File
import javax.inject.Inject

@AndroidEntryPoint
class NovelSettingsFragment : BaseComposeSettingsFragment(R.string.novel_settings) {

	@Inject
	lateinit var epubImporter: LocalEpubImporter

	private var onCustomFontPicked: ((String) -> Unit)? = null

	private val fontPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
		val cb = onCustomFontPicked
		onCustomFontPicked = null
		if (uri == null || cb == null) return@registerForActivityResult
		lifecycleScope.launch {
			val path = withContext(Dispatchers.IO) {
				runCatching {
					val dir = File(requireContext().filesDir, "novel_addon_data/fonts").apply { mkdirs() }
					val dest = File(dir, "custom_${System.currentTimeMillis()}.ttf")
					requireContext().contentResolver.openInputStream(uri)?.use { input ->
						dest.outputStream().use { output -> input.copyTo(output) }
					} ?: return@runCatching null
					dest.absolutePath
				}.getOrNull()
			}
			if (!path.isNullOrBlank()) cb(path)
		}
	}

	private val epubPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
		if (uri == null) return@registerForActivityResult
		lifecycleScope.launch {
			epubImporter.importEpub(uri).onSuccess { manga ->
				Toast.makeText(requireContext(), "Imported \"${manga.title}\" to Library", Toast.LENGTH_SHORT).show()
				router.openReader(manga)
			}.onFailure { err ->
				Toast.makeText(requireContext(), err.message ?: "EPUB import failed", Toast.LENGTH_LONG).show()
			}
		}
	}

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View = ComposeView(requireContext()).apply {
		setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		setContent {
			KurohaTheme {
				NovelSettingsScreen(
					onPickCustomFont = { cb ->
						onCustomFontPicked = cb
						fontPicker.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream", "*/*"))
					},
					onImportEpub = {
						epubPicker.launch(arrayOf("application/epub+zip", "application/octet-stream", "*/*"))
					},
				)
			}
		}
	}
}

private data class NovelReaderPrefsModel(
	val fontSizeSp: Float = 18f,
	val lineHeightMult: Float = 1.6f,
	val paragraphSpacingDp: Float = 12f,
	val sideMarginDp: Float = 20f,
	val fontFamilyKey: String = "serif",
	val customFontPath: String? = null,
	val justify: Boolean = false,
	val bionicReading: Boolean = false,
	val themeName: String = "SYSTEM",
) {
	fun save(file: File) {
		runCatching {
			file.parentFile?.mkdirs()
			val obj = JSONObject().apply {
				put("fontSizeSp", fontSizeSp.toDouble())
				put("lineHeightMult", lineHeightMult.toDouble())
				put("paragraphSpacingDp", paragraphSpacingDp.toDouble())
				put("sideMarginDp", sideMarginDp.toDouble())
				put("fontFamilyKey", fontFamilyKey)
				put("customFontPath", customFontPath ?: "")
				put("justify", justify)
				put("bionicReading", bionicReading)
				put("themeName", themeName)
			}
			file.writeText(obj.toString())
		}
	}

	companion object {
		fun load(file: File): NovelReaderPrefsModel {
			if (!file.exists()) return NovelReaderPrefsModel()
			return runCatching {
				val obj = JSONObject(file.readText())
				NovelReaderPrefsModel(
					fontSizeSp = obj.optDouble("fontSizeSp", 18.0).toFloat().coerceIn(12f, 34f),
					lineHeightMult = obj.optDouble("lineHeightMult", 1.6).toFloat().coerceIn(1.2f, 2.2f),
					paragraphSpacingDp = obj.optDouble("paragraphSpacingDp", 12.0).toFloat().coerceIn(4f, 28f),
					sideMarginDp = obj.optDouble("sideMarginDp", 20.0).toFloat().coerceIn(8f, 48f),
					fontFamilyKey = obj.optString("fontFamilyKey", "serif"),
					customFontPath = obj.optString("customFontPath").takeIf { it.isNotBlank() && File(it).exists() },
					justify = obj.optBoolean("justify", false),
					bionicReading = obj.optBoolean("bionicReading", false),
					themeName = obj.optString("themeName", "SYSTEM"),
				)
			}.getOrDefault(NovelReaderPrefsModel())
		}
	}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NovelSettingsScreen(
	onPickCustomFont: ((String) -> Unit) -> Unit,
	onImportEpub: () -> Unit,
) {
	val context = LocalContext.current
	val prefsFile = remember { File(context.filesDir, "novel_addon_data/reader_prefs.json") }
	var prefs by remember { mutableStateOf(NovelReaderPrefsModel.load(prefsFile)) }

	fun update(block: (NovelReaderPrefsModel) -> NovelReaderPrefsModel) {
		val next = block(prefs)
		prefs = next
		next.save(prefsFile)
	}

	SettingsScaffold {
		item {
			Surface(
				shape = RoundedCornerShape(20.dp),
				color = MaterialTheme.colorScheme.surfaceContainerLow,
				modifier = Modifier.fillMaxWidth(),
			) {
				Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
					Text("Reading Theme", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
					FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
						listOf(
							"SYSTEM" to "System",
							"PAPER" to "Paper",
							"SEPIA" to "Sepia",
							"DARK" to "Dark",
							"OLED" to "OLED",
						).forEach { (key, label) ->
							FilterChip(
								selected = prefs.themeName == key,
								onClick = { update { it.copy(themeName = key) } },
								label = { Text(label) },
							)
						}
					}
				}
			}
		}

		item { Spacer(Modifier.height(12.dp)) }

		item {
			Surface(
				shape = RoundedCornerShape(20.dp),
				color = MaterialTheme.colorScheme.surfaceContainerLow,
				modifier = Modifier.fillMaxWidth(),
			) {
				Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
					Text("Typography & Layout", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

					FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
						listOf("serif" to "Serif", "sans" to "Sans", "mono" to "Mono").forEach { (key, label) ->
							FilterChip(
								selected = prefs.fontFamilyKey == key,
								onClick = { update { it.copy(fontFamilyKey = key) } },
								label = { Text(label) },
							)
						}
						FilledTonalButton(
							onClick = {
								onPickCustomFont { path ->
									update { it.copy(fontFamilyKey = "custom", customFontPath = path) }
								}
							},
						) {
							Text(if (prefs.customFontPath != null) "Custom Font ✓" else "Load TTF/OTF")
						}
					}

					NovelSliderRow(
						label = "Font Size (${prefs.fontSizeSp.toInt()} sp)",
						value = prefs.fontSizeSp,
						range = 12f..34f,
						onChange = { v -> update { it.copy(fontSizeSp = v) } },
					)
					NovelSliderRow(
						label = "Line Height (${String.format("%.1f", prefs.lineHeightMult)}x)",
						value = prefs.lineHeightMult,
						range = 1.2f..2.2f,
						onChange = { v -> update { it.copy(lineHeightMult = v) } },
					)
					NovelSliderRow(
						label = "Paragraph Spacing (${prefs.paragraphSpacingDp.toInt()} dp)",
						value = prefs.paragraphSpacingDp,
						range = 4f..28f,
						onChange = { v -> update { it.copy(paragraphSpacingDp = v) } },
					)
					NovelSliderRow(
						label = "Side Margins (${prefs.sideMarginDp.toInt()} dp)",
						value = prefs.sideMarginDp,
						range = 8f..48f,
						onChange = { v -> update { it.copy(sideMarginDp = v) } },
					)

					Row(
						modifier = Modifier.fillMaxWidth(),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.SpaceBetween,
					) {
						Column(modifier = Modifier.weight(1f)) {
							Text("Justify Text", style = MaterialTheme.typography.bodyMedium)
							Text(
								"Align paragraphs evenly across both edges",
								style = MaterialTheme.typography.bodySmall,
								color = MaterialTheme.colorScheme.onSurfaceVariant,
							)
						}
						Switch(
							checked = prefs.justify,
							onCheckedChange = { checked -> update { it.copy(justify = checked) } },
						)
					}

					Row(
						modifier = Modifier.fillMaxWidth(),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.SpaceBetween,
					) {
						Column(modifier = Modifier.weight(1f)) {
							Text("Bionic Reading", style = MaterialTheme.typography.bodyMedium)
							Text(
								"Emphasize opening letters of each word for faster scanning",
								style = MaterialTheme.typography.bodySmall,
								color = MaterialTheme.colorScheme.onSurfaceVariant,
							)
						}
						Switch(
							checked = prefs.bionicReading,
							onCheckedChange = { checked -> update { it.copy(bionicReading = checked) } },
						)
					}
				}
			}
		}

		item { Spacer(Modifier.height(12.dp)) }

		item {
			Surface(
				shape = RoundedCornerShape(20.dp),
				color = MaterialTheme.colorScheme.surfaceContainerLow,
				modifier = Modifier.fillMaxWidth(),
			) {
				Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
					Text("Offline EPUB Books", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
					Text(
						"Imported EPUBs are added directly to your Library & History with cover art and sync-ready progress.",
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
					Button(onClick = onImportEpub, modifier = Modifier.fillMaxWidth()) {
						Text("Import EPUB to Library")
					}
				}
			}
		}

		item { Spacer(Modifier.height(24.dp)) }
	}
}

@Composable
private fun NovelSliderRow(
	label: String,
	value: Float,
	range: ClosedFloatingPointRange<Float>,
	onChange: (Float) -> Unit,
) {
	Column {
		Text(label, style = MaterialTheme.typography.labelMedium)
		Slider(value = value, onValueChange = onChange, valueRange = range)
	}
}
