package org.koitharu.kotatsu.settings.addons

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.novel.addon.NovelAddonConstants
import org.koitharu.kotatsu.novel.addon.NovelAddonManager
import org.koitharu.kotatsu.novel.addon.NovelAddonStatus
import org.koitharu.kotatsu.settings.SettingsActivity
import org.koitharu.kotatsu.settings.compose.BaseComposeSettingsFragment
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import org.koitharu.kotatsu.settings.compose.SettingsScaffold
import org.koitharu.kotatsu.settings.sources.catalog.ExtensionStoreManager
import javax.inject.Inject

@AndroidEntryPoint
class AddonsSettingsFragment : BaseComposeSettingsFragment(R.string.addons) {

	@Inject
	lateinit var addonManager: NovelAddonManager

	@Inject
	lateinit var extensionStoreManager: ExtensionStoreManager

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
					extensionStoreManager = extensionStoreManager,
					onOpenExtensionStores = { router.openExtensionStores() },
					onOpenExtensionsCatalog = { router.openSourcesCatalog() },
					onOpenNovelSettings = {
						(activity as? SettingsActivity)?.openFragment(
							NovelSettingsFragment::class.java,
							null,
							isFromRoot = false,
						)
					},
				)
			}
		}
	}
}

@Composable
private fun AddonsScreen(
	addonManager: NovelAddonManager,
	extensionStoreManager: ExtensionStoreManager,
	onOpenExtensionStores: () -> Unit,
	onOpenExtensionsCatalog: () -> Unit,
	onOpenNovelSettings: () -> Unit,
) {
	val scope = rememberCoroutineScope()
	val status by addonManager.status.collectAsState()
	val stores by extensionStoreManager.states.collectAsState()
	var isAddingLnRepo by remember { mutableStateOf(false) }
	var repoMessage by remember { mutableStateOf<String?>(null) }

	val hasLnRepo = remember(stores) {
		stores.any { it.store.indexUrl.contains("lnreader", ignoreCase = true) }
	}

	LaunchedEffect(status) {
		if (status is NovelAddonStatus.Installed && (status as NovelAddonStatus.Installed).loaded) {
			extensionStoreManager.initialize()
			addonManager.checkForUpdate()
		}
	}

	SettingsScaffold {
		item {
			NovelAddonCard(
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
				Surface(
					shape = RoundedCornerShape(20.dp),
					color = MaterialTheme.colorScheme.surfaceContainerLow,
					modifier = Modifier.fillMaxWidth(),
				) {
					Column(
						modifier = Modifier.padding(16.dp),
						verticalArrangement = Arrangement.spacedBy(10.dp),
					) {
						Text(
							text = "Getting Started",
							style = MaterialTheme.typography.titleMedium,
							fontWeight = FontWeight.SemiBold,
						)
						Text(
							text = "Novel sources appear right inside Explore, Search, and Extensions Catalog alongside manga. Manage LNReader repos in Extension Stores.",
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
						)
						if (!hasLnRepo) {
							Button(
								onClick = {
									scope.launch {
										isAddingLnRepo = true
										repoMessage = null
										val res = extensionStoreManager.validateAndAdd(
											NovelAddonConstants.DEFAULT_LNREADER_REPO,
										)
										repoMessage = res.fold(
											onSuccess = { "LNReader repository added to Extension Stores." },
											onFailure = { it.message ?: "Failed to add LNReader repository" },
										)
										isAddingLnRepo = false
									}
								},
								enabled = !isAddingLnRepo,
								modifier = Modifier.fillMaxWidth(),
							) {
								Text(if (isAddingLnRepo) "Adding LNReader Store…" else "Add LNReader Official Store")
							}
						}
						if (repoMessage != null) {
							Text(
								text = repoMessage.orEmpty(),
								style = MaterialTheme.typography.labelMedium,
								color = MaterialTheme.colorScheme.primary,
							)
						}
						Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
							FilledTonalButton(
								onClick = onOpenExtensionsCatalog,
								modifier = Modifier.weight(1f),
							) { Text("Extensions") }
							FilledTonalButton(
								onClick = onOpenExtensionStores,
								modifier = Modifier.weight(1f),
							) { Text("Stores") }
						}
						OutlinedButton(
							onClick = onOpenNovelSettings,
							modifier = Modifier.fillMaxWidth(),
						) { Text("Novel Reader Settings & EPUB Import") }
					}
				}
			}
		}

		item { Spacer(Modifier.height(24.dp)) }
	}
}

@Composable
private fun NovelAddonCard(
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
						text = "Adds LNReader JS plugins & local EPUB reading with Google Drive sync",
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
