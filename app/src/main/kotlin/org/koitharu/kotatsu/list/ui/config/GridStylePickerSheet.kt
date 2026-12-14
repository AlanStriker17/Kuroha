package org.koitharu.kotatsu.list.ui.config

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.viewModels
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.GridBadgeKind
import org.koitharu.kotatsu.core.prefs.GridScrimKind
import org.koitharu.kotatsu.core.prefs.GridStyleSpec
import org.koitharu.kotatsu.core.prefs.GridStyleSpecs
import org.koitharu.kotatsu.core.prefs.LibraryGridStyle
import org.koitharu.kotatsu.core.ui.sheet.BaseAdaptiveSheet
import org.koitharu.kotatsu.core.ui.sheet.SheetContentPadding
import org.koitharu.kotatsu.core.ui.sheet.SheetRows
import org.koitharu.kotatsu.core.util.ext.consume
import org.koitharu.kotatsu.databinding.SheetGridStyleBinding
import org.koitharu.kotatsu.settings.compose.KurohaTheme

/**
 * Picker for [LibraryGridStyle]. Hosted on [BaseAdaptiveSheet] like the list-options sheet, so
 * phones get a bottom sheet and tablets a side sheet. Each row's mini preview is drawn from the
 * same [GridStyleSpec] the adapter resolves, so preview and card cannot drift.
 */
@AndroidEntryPoint
class GridStylePickerSheet : BaseAdaptiveSheet<SheetGridStyleBinding>() {

	private val viewModel by viewModels<GridStylePickerViewModel>()

	/**
	 * Preview cards are drawn smaller than the real grid card so multiple styles fit in the sheet.
	 * The scrim height is scaled by this factor to match the visual proportions of the real card.
	 */
	private const val PREVIEW_SCALE = 0.4375f

	override fun onCreateViewBinding(
		inflater: LayoutInflater,
		container: ViewGroup?,
	) = SheetGridStyleBinding.inflate(inflater, container, false)

	override fun onViewBindingCreated(binding: SheetGridStyleBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		binding.composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		binding.composeView.setContent {
			KurohaTheme {
				SheetRows {
					Content()
				}
			}
		}
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
		val typeMask = WindowInsetsCompat.Type.systemBars()
		viewBinding?.scrollView?.updatePadding(
			bottom = insets.getInsets(typeMask).bottom,
		)
		return insets.consume(v, typeMask, bottom = true)
	}

	@Composable
	private fun Content() {
		var selected by remember { mutableStateOf(viewModel.gridStyle) }
		Column(
			modifier = Modifier
				.padding(horizontal = SheetContentPadding)
				.padding(top = 4.dp, bottom = 16.dp),
			verticalArrangement = Arrangement.spacedBy(4.dp),
		) {
			LibraryGridStyle.entries.forEach { style ->
				StyleRow(
					spec = GridStyleSpecs.forStyle(style),
					label = stringResource(style.labelRes),
					isSelected = selected == style,
					onClick = {
						selected = style
						viewModel.gridStyle = style
						dismiss()
					},
				)
			}
		}
	}

	@Composable
	private fun StyleRow(
		spec: GridStyleSpec,
		label: String,
		isSelected: Boolean,
		onClick: () -> Unit,
	) {
		val cs = MaterialTheme.colorScheme
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.clip(RoundedCornerShape(16.dp))
				.background(if (isSelected) cs.secondaryContainer else Color.Transparent)
				.clickable(onClick = onClick)
				.padding(horizontal = 12.dp, vertical = 10.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			GridStylePreview(spec)
			Spacer(Modifier.width(16.dp))
			Text(
				text = label,
				style = MaterialTheme.typography.titleMedium,
				color = if (isSelected) cs.onSecondaryContainer else cs.onSurface,
				modifier = Modifier.weight(1f),
			)
			if (isSelected) {
				Icon(
					painter = painterResource(R.drawable.ic_check),
					contentDescription = null,
					tint = cs.primary,
					modifier = Modifier.size(24.dp),
				)
			}
		}
	}

	@Composable
	private fun GridStylePreview(spec: GridStyleSpec) {
		val cs = MaterialTheme.colorScheme
		// Null corners in the spec keep the XML cover shape (cover_corner_large, 16dp).
		val top = (spec.cornerTopDp ?: 16f).dp
		val bottom = (spec.cornerBottomDp ?: 16f).dp
		val coverShape = RoundedCornerShape(
			topStart = top,
			topEnd = top,
			bottomStart = bottom,
			bottomEnd = bottom,
		)
		val outerShape = if (spec.useFooter) {
			RoundedCornerShape(topStart = top, topEnd = top, bottomStart = 0.dp, bottomEnd = 0.dp)
		} else {
			coverShape
		}
		Column(
			modifier = Modifier
				.width(52.dp)
				.then(
					if (spec.elevationDp > 0f) {
						Modifier.shadow(spec.elevationDp.dp, outerShape)
					} else {
						Modifier
					},
				),
		) {
			Box(
				modifier = Modifier
					.fillMaxWidth()
					.height(64.dp)
					.then(
						if (spec.borderWidthDp > 0f) {
							Modifier.border(spec.borderWidthDp.dp, cs.outlineVariant, coverShape)
						} else {
							Modifier
						},
					)
					.clip(coverShape)
					.background(cs.surfaceVariant),
			) {
				if (spec.scrim == GridScrimKind.PALETTE_TINT) {
					Box(
						modifier = Modifier
							.align(Alignment.BottomCenter)
							.fillMaxWidth()
							.height((spec.scrimHeightDp * PREVIEW_SCALE).dp)
							.background(
								Brush.verticalGradient(
									listOf(Color.Transparent, cs.primary.copy(alpha = 0.65f)),
								),
							),
					)
				}
				if (spec.badge == GridBadgeKind.PILL) {
					Box(
						modifier = Modifier
							.align(Alignment.TopEnd)
							.padding(4.dp)
							.size(width = 16.dp, height = 12.dp)
							.clip(CircleShape)
							.background(cs.error),
						contentAlignment = Alignment.Center,
					) {
						Text(
							text = "3",
							style = MaterialTheme.typography.labelSmall,
							color = cs.onError,
						)
					}
				}
			}
			if (spec.useFooter) {
				Box(
					modifier = Modifier
						.fillMaxWidth()
						.height(20.dp)
						.background(cs.surfaceContainerHigh)
						.padding(horizontal = 6.dp),
					contentAlignment = Alignment.CenterStart,
				) {
					Row(verticalAlignment = Alignment.CenterVertically) {
						Box(
							modifier = Modifier
								.weight(1f)
								.height(4.dp)
								.clip(CircleShape)
								.background(cs.onSurfaceVariant.copy(alpha = 0.7f)),
						)
						Spacer(Modifier.width(6.dp))
						Text(
							text = "3",
							style = MaterialTheme.typography.labelSmall,
							color = cs.onSurfaceVariant,
						)
					}
				}
			} else {
				Spacer(Modifier.height(5.dp))
				Box(
					modifier = Modifier
						.fillMaxWidth()
						.height(4.dp)
						.clip(CircleShape)
						.background(cs.onSurfaceVariant.copy(alpha = 0.55f)),
				)
				Spacer(Modifier.height(3.dp))
				Box(
					modifier = Modifier
						.fillMaxWidth(0.65f)
						.height(4.dp)
						.clip(CircleShape)
						.background(cs.onSurfaceVariant.copy(alpha = 0.4f)),
				)
			}
		}
	}
}
