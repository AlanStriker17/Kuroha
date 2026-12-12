package org.koitharu.kotatsu.settings.about.changelog

import android.os.Bundle
import android.text.method.LinkMovementMethod
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.viewModels
import dagger.hilt.android.AndroidEntryPoint
import io.noties.markwon.Markwon
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.exceptions.resolve.DialogErrorObserver
import org.koitharu.kotatsu.core.github.AppVersion
import org.koitharu.kotatsu.core.util.ext.observeEvent
import org.koitharu.kotatsu.settings.compose.BaseComposeSettingsFragment
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import org.koitharu.kotatsu.settings.compose.SettingsScaffold

@AndroidEntryPoint
class ChangelogFragment : BaseComposeSettingsFragment(R.string.changelog) {

	private val viewModel: ChangelogViewModel by viewModels()

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View = ComposeView(requireContext()).apply {
		setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		setContent {
			KurohaTheme {
				val versions by viewModel.versions.collectAsState()
				val isLoading by viewModel.isLoading.collectAsState()
				ChangelogScreen(
					versions = versions,
					isLoading = isLoading,
				)
			}
		}
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		viewModel.onError.observeEvent(viewLifecycleOwner, DialogErrorObserver(view, this))
	}
}

@Composable
private fun ChangelogScreen(
	versions: List<AppVersion>?,
	isLoading: Boolean,
) {
	val context = LocalContext.current
	val markwon = remember(context) { Markwon.create(context) }

	SettingsScaffold {
		if (isLoading && versions == null) {
			item {
				Box(
					modifier = Modifier
						.fillMaxWidth()
						.padding(vertical = 96.dp),
					contentAlignment = Alignment.Center,
				) {
					LoadingIndicator()
				}
			}
		} else {
			val list = versions.orEmpty()
			list.forEachIndexed { index, version ->
				item {
					ChangelogReleaseCard(
						version = version,
						isLatest = index == 0,
						markwon = markwon,
					)
					Spacer(Modifier.height(12.dp))
				}
			}
		}
		item { Spacer(Modifier.height(24.dp)) }
	}
}

@Composable
private fun ChangelogReleaseCard(
	version: AppVersion,
	isLatest: Boolean,
	markwon: Markwon,
) {
	val colors = MaterialTheme.colorScheme
	val textColorArgb = colors.onSurfaceVariant.toArgb()
	val linkColorArgb = colors.primary.toArgb()
	val parsed = remember(version.id, version.description) {
		markwon.toMarkdown(version.description.trim())
	}

	Surface(
		shape = RoundedCornerShape(24.dp),
		color = colors.surfaceContainer,
		modifier = Modifier.fillMaxWidth(),
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 18.dp, vertical = 16.dp),
		) {
			Row(
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Surface(
					shape = CircleShape,
					color = if (isLatest) colors.primaryContainer else colors.secondaryContainer,
				) {
					Text(
						text = version.name,
						style = MaterialTheme.typography.titleSmall,
						fontWeight = FontWeight.SemiBold,
						color = if (isLatest) colors.onPrimaryContainer else colors.onSecondaryContainer,
						modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
					)
				}
				if (isLatest) {
					Surface(
						shape = CircleShape,
						color = colors.tertiaryContainer,
					) {
						Text(
							text = stringResource(R.string.latest),
							style = MaterialTheme.typography.labelSmall,
							color = colors.onTertiaryContainer,
							modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
						)
					}
				}
			}
			if (version.description.isNotBlank()) {
				Spacer(Modifier.height(12.dp))
				AndroidView(
					factory = { ctx ->
						TextView(ctx).apply {
							setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
							setLineSpacing(0f, 1.25f)
							setTextIsSelectable(true)
							movementMethod = LinkMovementMethod.getInstance()
						}
					},
					update = { tv ->
						tv.setTextColor(textColorArgb)
						tv.setLinkTextColor(linkColorArgb)
						markwon.setParsedMarkdown(tv, parsed)
					},
					modifier = Modifier.fillMaxWidth(),
				)
			}
		}
	}
}
