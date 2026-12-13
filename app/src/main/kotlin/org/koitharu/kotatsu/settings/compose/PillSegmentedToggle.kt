package org.koitharu.kotatsu.settings.compose

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Borderless Material 3 Expressive segmented capsule with a spring-animated gliding inner pill
 * and subtle mid-flight horizontal stretch.
 *
 * All per-frame motion (pill glide, elastic stretch, and label color crossfade) runs purely in
 * the draw phase with zero recompositions per frame, and [onSelect] is dispatched after the first
 * animation frame commits so heavy downstream list updates never stall the initial glide.
 *
 * When [scrollable] is false (default) and [fillWidth] is true, segments share equal width across [fillMaxWidth].
 * When [scrollable] is true, each segment sizes to its label and the capsule scrolls horizontally.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun <T> PillSegmentedToggle(
	options: List<Pair<T, String>>,
	selected: T,
	onSelect: (T) -> Unit,
	modifier: Modifier = Modifier,
	scrollable: Boolean = false,
	fillWidth: Boolean = true,
	enabled: Boolean = true,
	onLongSelect: ((T) -> Unit)? = null,
) {
	if (options.isEmpty()) return
	val cs = MaterialTheme.colorScheme
	val motion = MaterialTheme.motionScheme
	val haptic = LocalHapticFeedback.current
	val scope = rememberCoroutineScope()
	val externalSelectedIndex = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
	var targetIndex by remember(options.size) { mutableIntStateOf(externalSelectedIndex) }
	val animatedPos = remember(options.size) { Animatable(externalSelectedIndex.toFloat()) }
	val stretchMaxPx = with(LocalDensity.current) { 6.dp.toPx() }
	val tabLefts = remember(options.size) { IntArray(options.size) }
	val tabWidths = remember(options.size) { IntArray(options.size) }
	val interactionSources = remember(options.size) { List(options.size) { MutableInteractionSource() } }
	val scrollState = rememberScrollState()
	val activeColor = cs.onPrimary
	val inactiveColor = cs.onSurfaceVariant
	val pillColor = cs.primary
	val labelStyle = MaterialTheme.typography.labelLarge
	val semiBoldLabelStyle = remember(labelStyle) { labelStyle.copy(fontWeight = FontWeight.SemiBold) }

	LaunchedEffect(externalSelectedIndex) {
		targetIndex = externalSelectedIndex
	}

	LaunchedEffect(targetIndex) {
		if (scrollable && targetIndex in tabLefts.indices && scrollState.viewportSize > 0) {
			val center = tabLefts[targetIndex] + tabWidths[targetIndex] / 2
			val desired = (center - scrollState.viewportSize / 2).coerceIn(0, scrollState.maxValue)
			launch { scrollState.animateScrollTo(desired) }
		}
		animatedPos.animateTo(
			targetValue = targetIndex.toFloat(),
			animationSpec = motion.defaultSpatialSpec(),
		)
	}

	val expandEqual = !scrollable && fillWidth
	val trackModifier = when {
		fillWidth && !scrollable -> modifier.fillMaxWidth()
		else -> modifier
	}

	Surface(
		shape = CircleShape,
		color = cs.surfaceContainer,
		modifier = trackModifier,
	) {
		Layout(
			modifier = Modifier
				.then(if (scrollable) Modifier.horizontalScroll(scrollState) else Modifier)
				.then(if (expandEqual) Modifier.fillMaxWidth() else Modifier)
				.padding(3.dp)
				.graphicsLayer()
				.drawBehind {
					if (options.isEmpty()) return@drawBehind
					val maxIdx = (options.size - 1).coerceAtLeast(0)
					val pos = animatedPos.value.coerceIn(0f, maxIdx.toFloat())
					val i0 = floor(pos).toInt().coerceIn(0, maxIdx)
					val i1 = ceil(pos).toInt().coerceIn(0, maxIdx)
					val frac = pos - i0
					val l0 = tabLefts[i0].toFloat()
					val l1 = tabLefts[i1].toFloat()
					val w0 = tabWidths[i0].toFloat()
					val w1 = tabWidths[i1].toFloat()
					if (w0 <= 0f || w1 <= 0f) return@drawBehind

					val baseLeft = l0 + (l1 - l0) * frac
					val baseWidth = w0 + (w1 - w0) * frac
					val stretch = sin(frac * PI).toFloat() * stretchMaxPx
					val rawLeft = (baseLeft - stretch * 0.5f).coerceAtLeast(0f)
					val drawWidth = (baseWidth + stretch).coerceAtMost(size.width - rawLeft)
					val drawLeft = if (layoutDirection == LayoutDirection.Rtl) {
						size.width - rawLeft - drawWidth
					} else {
						rawLeft
					}
					val r = size.height * 0.5f
					drawRoundRect(
						color = pillColor,
						topLeft = Offset(drawLeft, 0f),
						size = Size(drawWidth, size.height),
						cornerRadius = CornerRadius(r, r),
					)
				},
			content = {
				options.forEachIndexed { index, (value, label) ->
					Box(
						contentAlignment = Alignment.Center,
						modifier = Modifier
							.heightIn(min = 38.dp)
							.clip(CircleShape)
							.combinedClickable(
								enabled = enabled,
								interactionSource = interactionSources[index],
								indication = null,
								onLongClick = onLongSelect?.let { handler ->
									{
										haptic.performHapticFeedback(HapticFeedbackType.LongPress)
										handler(value)
									}
								},
								onClick = {
									if (index != targetIndex) {
										haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
										targetIndex = index
										scope.launch {
											withFrameNanos { }
											onSelect(value)
										}
									}
								},
							)
							.padding(horizontal = if (expandEqual) 12.dp else 16.dp, vertical = 8.dp),
					) {
						BasicText(
							text = label,
							style = semiBoldLabelStyle,
							color = {
								val progress = (1f - abs(animatedPos.value - index)).coerceIn(0f, 1f)
								lerp(inactiveColor, activeColor, progress)
							},
							maxLines = 1,
							softWrap = false,
							overflow = TextOverflow.Ellipsis,
						)
					}
				}
			},
		) { measurables, constraints ->
			val count = measurables.size
			if (count == 0) {
				return@Layout layout(0, 0) {}
			}
			val placeables = if (expandEqual && constraints.hasBoundedWidth) {
				val baseW = constraints.maxWidth / count
				val rem = constraints.maxWidth - baseW * count
				measurables.mapIndexed { idx, m ->
					val w = baseW + if (idx < rem) 1 else 0
					m.measure(
						Constraints(
							minWidth = w,
							maxWidth = w,
							minHeight = constraints.minHeight,
							maxHeight = constraints.maxHeight,
						),
					)
				}
			} else {
				val childConstraints = constraints.copy(minWidth = 0)
				measurables.map { it.measure(childConstraints) }
			}
			val height = placeables.maxOfOrNull { it.height } ?: 0
			var x = 0
			placeables.forEachIndexed { idx, p ->
				tabLefts[idx] = x
				tabWidths[idx] = p.width
				x += p.width
			}
			val totalWidth = if (expandEqual && constraints.hasBoundedWidth) {
				constraints.maxWidth
			} else {
				x
			}
			layout(totalWidth, height) {
				placeables.forEachIndexed { idx, p ->
					val y = ((height - p.height) * 0.5f).roundToInt()
					p.placeRelative(tabLefts[idx], y)
				}
			}
		}
	}
}

/**
 * Borderless Material 3 Expressive tonal dropdown pill for category, language, and rating filters.
 */
@Composable
fun TonalFilterPill(
	selected: Boolean,
	label: String,
	@DrawableRes leadingIconRes: Int,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val cs = MaterialTheme.colorScheme
	Surface(
		onClick = onClick,
		shape = CircleShape,
		color = if (selected) cs.secondaryContainer else cs.surfaceContainerHigh,
		contentColor = if (selected) cs.onSecondaryContainer else cs.onSurfaceVariant,
		modifier = modifier,
	) {
		Row(
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(8.dp),
			modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
		) {
			Icon(
				painter = painterResource(leadingIconRes),
				contentDescription = null,
				modifier = Modifier.size(18.dp),
			)
			Text(
				text = label,
				style = MaterialTheme.typography.labelLarge,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
				modifier = Modifier.weight(1f, fill = false),
			)
			Icon(
				painter = painterResource(R.drawable.ic_expand_more),
				contentDescription = null,
				modifier = Modifier.size(18.dp),
			)
		}
	}
}
