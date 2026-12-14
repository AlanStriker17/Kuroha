package org.koitharu.kotatsu.settings.addons

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.novel.NovelMangaSource
import org.koitharu.kotatsu.novel.NovelReaderActivity
import org.koitharu.kotatsu.novel.addon.NovelAddonManager
import org.koitharu.kotatsu.novel.addon.NovelAddonStatus
import org.koitharu.kotatsu.novel.addon.NovelPluginInfo
import org.koitharu.kotatsu.settings.compose.BaseComposeSettingsFragment
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import org.koitharu.kotatsu.settings.compose.SettingsScaffold
import java.io.File
import javax.inject.Inject

@AndroidEntryPoint
class AddonsSettingsFragment : BaseComposeSettingsFragment(R.string.addons) {

	@Inject
	lateinit var addonManager: NovelAddonManager

	private val epubPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
		if (uri != null) {
			startActivity(NovelReaderActivity.newEpubUriIntent(requireContext(), uri))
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
				AddonsScreen(
					addonManager = addonManager,
					onPickEpub = {
						epubPicker.launch(arrayOf("application/epub+zip", "application/octet-stream", "*/*"))
					},
					onOpenEpubPath = { path ->
						startActivity(NovelReaderActivity.newEpubIntent(requireContext(), path))
					},
					onBrowseSource = { source ->
						router.openList(source, null, null)
					},
				)
			}
		}
	}
}

@Composable
private fun AddonsScreen(
	addonManager: NovelAddonManager,
	onPickEpub: () -> Unit,
	onOpenEpubPath: (String) -> Unit,
	onBrowseSource: (NovelMangaSource) -> Unit,
) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val status by addonManager.status.collectAsState()
	val installedSources by addonManager.installedSources.collectAsState()

	var repoUrls by remember { mutableStateOf<List<String>>(emptyList()) }
	var catalogPlugins by remember { mutableStateOf<List<NovelPluginInfo>>(emptyList()) }
	var isLoadingCatalog by remember { mutableStateOf(false) }
	var catalogError by remember { mutableStateOf<String?>(null) }
	var searchQuery by remember { mutableStateOf("") }
	var showAddRepoDialog by remember { mutableStateOf(false) }
	var busyPluginId by remember { mutableStateOf<String?>(null) }

	val recentEpubs = remember(status) {
		val prefs = context.getSharedPreferences(NovelReaderActivity.EPUB_PREFS, Context.MODE_PRIVATE)
		prefs.getStringSet(NovelReaderActivity.KEY_RECENT_EPUBS, emptySet()).orEmpty()
			.mapNotNull { entry ->
				val idx = entry.indexOf('|')
				if (idx <= 0) null else entry.substring(0, idx) to entry.substring(idx + 1)
			}
			.filter { File(it.first).exists() }
	}

	fun loadCatalog() {
		val engine = addonManager.getEngineOrNull() ?: return
		repoUrls = engine.getRepoUrls()
		scope.launch {
			isLoadingCatalog = true
			catalogError = null
			val all = mutableListOf<NovelPluginInfo>()
			withContext(Dispatchers.IO) {
				for (repo in repoUrls) {
					runCatching { engine.fetchRepoPlugins(repo) }
						.onSuccess { all.addAll(it) }
						.onFailure { catalogError = it.message }
				}
			}
			catalogPlugins = all.distinctBy { it.id }
			isLoadingCatalog = false
		}
	}

	LaunchedEffect(status) {
		if (status is NovelAddonStatus.Installed && (status as NovelAddonStatus.Installed).loaded) {
			loadCatalog()
			addonManager.checkForUpdate()
		} else {
			catalogPlugins = emptyList()
		}
	}

	if (showAddRepoDialog) {
		AddRepoDialog(
			onDismiss = { showAddRepoDialog = false },
			onConfirm = { url ->
				showAddRepoDialog = false
				addonManager.getEngineOrNull()?.addRepoUrl(url.trim())
				loadCatalog()
			},
		)
	}

	SettingsScaffold {
		item {
			NovelAddonHeaderCard(
				status = status,
				onInstall = { scope.launch { addonManager.downloadAndInstall() } },
				onToggleEnabled = { addonManager.setEnabled(it) },
				onUninstall = { addonManager.uninstall() },
			)
		}

		val engineLoaded = status is NovelAddonStatus.Installed && (status as NovelAddonStatus.Installed).loaded
		if (engineLoaded) {
			item { Spacer(Modifier.height(12.dp)) }
			item {
				EpubCard(
					recentEpubs = recentEpubs,
					onPickEpub = onPickEpub,
					onOpenEpubPath = onOpenEpubPath,
				)
			}

			item { Spacer(Modifier.height(12.dp)) }
			item {
				InstalledSourcesCard(
					sources = installedSources,
					onBrowse = onBrowseSource,
					onUninstall = { pluginId ->
						scope.launch {
							withContext(Dispatchers.IO) {
								addonManager.getEngineOrNull()?.uninstallPlugin(pluginId)
							}
							addonManager.refreshInstalledSources()
						}
					},
				)
			}

			item { Spacer(Modifier.height(12.dp)) }
			item {
				PluginCatalogCard(
					repoUrls = repoUrls,
					plugins = catalogPlugins,
					installedIds = installedSources.map { it.pluginId }.toSet(),
					isLoading = isLoadingCatalog,
					error = catalogError,
					searchQuery = searchQuery,
					busyPluginId = busyPluginId,
					onSearchChange = { searchQuery = it },
					onAddRepo = { showAddRepoDialog = true },
					onRefresh = { loadCatalog() },
					onInstallPlugin = { plugin ->
						scope.launch {
							busyPluginId = plugin.id
							withContext(Dispatchers.IO) {
								addonManager.getEngineOrNull()?.installPlugin(plugin)
							}
							addonManager.refreshInstalledSources()
							busyPluginId = null
						}
					},
				)
			}
		}

		item { Spacer(Modifier.height(24.dp)) }
	}
}

@Composable
private fun NovelAddonHeaderCard(
	status: NovelAddonStatus,
	onInstall: () -> Unit,
	onToggleEnabled: (Boolean) -> Unit,
	onUninstall: () -> Unit,
) {
	Surface(
		shape = RoundedCornerShape(20.dp),
		color = MaterialTheme.colorScheme.surfaceContainerLow,
		modifier = Modifier.fillMaxWidth(),
	) {
		Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
			Row(
				modifier = Modifier.fillMaxWidth(),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Column(modifier = Modifier.weight(1f)) {
					Text(
						text = "Novel Reader Add-on",
						style = MaterialTheme.typography.titleMedium,
						fontWeight = FontWeight.SemiBold,
					)
					Text(
						text = "Optional LNReader JS plugins & local EPUB reader with sync",
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
				}
				if (status is NovelAddonStatus.Installed) {
					Switch(
						checked = status.enabled,
						onCheckedChange = onToggleEnabled,
					)
				}
			}

			when (status) {
				NovelAddonStatus.NotInstalled -> {
					Button(onClick = onInstall, modifier = Modifier.fillMaxWidth()) {
						Text("Download & Install Add-on")
					}
				}
				is NovelAddonStatus.Downloading -> {
					LinearProgressIndicator(
						progress = { status.progress },
						modifier = Modifier.fillMaxWidth(),
					)
					Text(
						text = "Downloading… ${(status.progress * 100).toInt()}%",
						style = MaterialTheme.typography.labelMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
				}
				is NovelAddonStatus.Installed -> {
					Text(
						text = buildString {
							append("Version ${status.version}")
							if (!status.enabled) append(" • Disabled")
							else if (status.loaded) append(" • Active")
							else append(" • Failed to load")
						},
						style = MaterialTheme.typography.labelMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
					Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
						if (status.updateAvailable != null) {
							Button(onClick = onInstall) {
								Text("Update to ${status.updateAvailable}")
							}
						}
						OutlinedButton(onClick = onUninstall) {
							Text("Uninstall")
						}
					}
				}
				is NovelAddonStatus.Error -> {
					Text(
						text = status.message,
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.error,
					)
					Button(onClick = onInstall) {
						Text("Retry Install")
					}
				}
			}
		}
	}
}

@Composable
private fun EpubCard(
	recentEpubs: List<Pair<String, String>>,
	onPickEpub: () -> Unit,
	onOpenEpubPath: (String) -> Unit,
) {
	Surface(
		shape = RoundedCornerShape(20.dp),
		color = MaterialTheme.colorScheme.surfaceContainerLow,
		modifier = Modifier.fillMaxWidth(),
	) {
		Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
			Text(
				text = "Local EPUB Books",
				style = MaterialTheme.typography.titleMedium,
				fontWeight = FontWeight.SemiBold,
			)
			FilledTonalButton(onClick = onPickEpub, modifier = Modifier.fillMaxWidth()) {
				Text("Open EPUB File")
			}
			recentEpubs.forEach { (path, title) ->
				Row(
					modifier = Modifier.fillMaxWidth(),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.SpaceBetween,
				) {
					Text(
						text = title,
						style = MaterialTheme.typography.bodyMedium,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
						modifier = Modifier.weight(1f),
					)
					TextButton(onClick = { onOpenEpubPath(path) }) {
						Text("Read")
					}
				}
			}
		}
	}
}

@Composable
private fun InstalledSourcesCard(
	sources: List<NovelMangaSource>,
	onBrowse: (NovelMangaSource) -> Unit,
	onUninstall: (String) -> Unit,
) {
	Surface(
		shape = RoundedCornerShape(20.dp),
		color = MaterialTheme.colorScheme.surfaceContainerLow,
		modifier = Modifier.fillMaxWidth(),
	) {
		Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
			Text(
				text = "Installed Novel Sources (${sources.size})",
				style = MaterialTheme.typography.titleMedium,
				fontWeight = FontWeight.SemiBold,
			)
			if (sources.isEmpty()) {
				Text(
					text = "No novel plugins installed yet. Install one from the catalog below.",
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
				)
			} else {
				sources.forEach { src ->
					Row(
						modifier = Modifier.fillMaxWidth(),
						verticalAlignment = Alignment.CenterVertically,
					) {
						Column(modifier = Modifier.weight(1f)) {
							Text(
								text = src.displayName,
								style = MaterialTheme.typography.bodyMedium,
								fontWeight = FontWeight.Medium,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
							Text(
								text = src.lang,
								style = MaterialTheme.typography.labelSmall,
								color = MaterialTheme.colorScheme.onSurfaceVariant,
							)
						}
						FilledTonalButton(onClick = { onBrowse(src) }) {
							Text("Browse")
						}
						Spacer(Modifier.width(6.dp))
						TextButton(onClick = { onUninstall(src.pluginId) }) {
							Text("Remove")
						}
					}
				}
			}
		}
	}
}

@Composable
private fun PluginCatalogCard(
	repoUrls: List<String>,
	plugins: List<NovelPluginInfo>,
	installedIds: Set<String>,
	isLoading: Boolean,
	error: String?,
	searchQuery: String,
	busyPluginId: String?,
	onSearchChange: (String) -> Unit,
	onAddRepo: () -> Unit,
	onRefresh: () -> Unit,
	onInstallPlugin: (NovelPluginInfo) -> Unit,
) {
	Surface(
		shape = RoundedCornerShape(20.dp),
		color = MaterialTheme.colorScheme.surfaceContainerLow,
		modifier = Modifier.fillMaxWidth(),
	) {
		Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
			Row(
				modifier = Modifier.fillMaxWidth(),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Text(
					text = "LNReader Plugin Catalog",
					style = MaterialTheme.typography.titleMedium,
					fontWeight = FontWeight.SemiBold,
				)
				Row {
					TextButton(onClick = onAddRepo) { Text("+ Repo") }
					TextButton(onClick = onRefresh) { Text("Refresh") }
				}
			}
			Text(
				text = "${repoUrls.size} repository configured • ${plugins.size} plugins",
				style = MaterialTheme.typography.labelSmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
			)
			OutlinedTextField(
				value = searchQuery,
				onValueChange = onSearchChange,
				placeholder = { Text("Search novel plugins…") },
				singleLine = true,
				modifier = Modifier.fillMaxWidth(),
			)
			if (isLoading) {
				LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
			}
			if (error != null) {
				Text(
					text = error,
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.error,
				)
			}
			val filtered = remember(plugins, searchQuery) {
				val q = searchQuery.trim()
				val list = if (q.isEmpty()) plugins else plugins.filter {
					it.name.contains(q, ignoreCase = true) ||
						it.lang.contains(q, ignoreCase = true) ||
						it.id.contains(q, ignoreCase = true)
				}
				list.take(40)
			}
			filtered.forEach { plugin ->
				val installed = plugin.id in installedIds
				Row(
					modifier = Modifier.fillMaxWidth(),
					verticalAlignment = Alignment.CenterVertically,
				) {
					Column(modifier = Modifier.weight(1f)) {
						Text(
							text = plugin.name,
							style = MaterialTheme.typography.bodyMedium,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
						Text(
							text = "${plugin.lang} • v${plugin.version}",
							style = MaterialTheme.typography.labelSmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
						)
					}
					when {
						busyPluginId == plugin.id -> Text("Installing…", style = MaterialTheme.typography.labelMedium)
						installed -> Text(
							"Installed",
							style = MaterialTheme.typography.labelMedium,
							color = MaterialTheme.colorScheme.primary,
						)
						else -> FilledTonalButton(onClick = { onInstallPlugin(plugin) }) {
							Text("Install")
						}
					}
				}
			}
		}
	}
}

@Composable
private fun AddRepoDialog(
	onDismiss: () -> Unit,
	onConfirm: (String) -> Unit,
) {
	var url by remember { mutableStateOf("") }
	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text("Add LNReader Plugin Repo") },
		text = {
			OutlinedTextField(
				value = url,
				onValueChange = { url = it },
				placeholder = { Text("https://…/plugins.min.json") },
				singleLine = true,
			)
		},
		confirmButton = {
			Button(
				onClick = { if (url.isNotBlank()) onConfirm(url) },
				enabled = url.isNotBlank(),
			) { Text("Add") }
		},
		dismissButton = {
			TextButton(onClick = onDismiss) { Text("Cancel") }
		},
	)
}
