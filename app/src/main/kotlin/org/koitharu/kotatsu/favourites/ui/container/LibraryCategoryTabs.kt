package org.koitharu.kotatsu.favourites.ui.container

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.favourites.ui.list.FavouritesListFragment.Companion.NO_ID
import org.koitharu.kotatsu.settings.compose.PillSegmentedToggle
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
internal fun LibraryCategoryTabs(
	items: List<FavouriteTabModel>,
	selectedIndex: Int,
	pagerPositionProvider: () -> Float,
	usePillStyle: Boolean,
	enabled: Boolean,
	onSelectIndex: (Int) -> Unit,
	onEditCategory: (Long) -> Unit,
	onDeleteCategory: (Long) -> Unit,
	onHideCategory: (Long) -> Unit,
	onManageCategories: () -> Unit,
) {
	if (items.isEmpty()) return
	val allLabel = stringResource(R.string.all_favourites)
	val trackingLabel = stringResource(R.string.tracking)
	val localLabel = stringResource(R.string.on_device)
	val bookmarksLabel = stringResource(R.string.bookmarks)

	val labels = remember(items, allLabel, trackingLabel, localLabel, bookmarksLabel) {
		items.map { item ->
			when (item.id) {
				FavouritesContainerViewModel.ID_LOCAL -> localLabel
				FavouritesContainerViewModel.ID_BOOKMARKS -> bookmarksLabel
				FavouritesContainerViewModel.ID_TRACKING -> trackingLabel
				else -> item.title ?: allLabel
			}
		}
	}

	var menuTabIndex by remember { mutableStateOf<Int?>(null) }

	if (usePillStyle) {
		val options = remember(items, labels) {
			items.indices.map { idx -> idx to labels[idx] }
		}
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 16.dp, vertical = 6.dp),
		) {
			PillSegmentedToggle(
				options = options,
				selected = selectedIndex.coerceIn(0, items.lastIndex),
				onSelect = onSelectIndex,
				scrollable = true,
				fillWidth = false,
				enabled = enabled,
				onLongSelect = { idx ->
					val item = items.getOrNull(idx) ?: return@PillSegmentedToggle
					if (item.isCustomOrAll()) {
						menuTabIndex = idx
					}
				},
			)
			val targetIdx = menuTabIndex
			val targetItem = targetIdx?.let { items.getOrNull(it) }
			if (targetItem != null) {
				CategoryTabContextMenu(
					expanded = true,
					categoryId = targetItem.id,
					onDismiss = { menuTabIndex = null },
					onEdit = { onEditCategory(targetItem.id) },
					onDelete = { onDeleteCategory(targetItem.id) },
					onHide = { onHideCategory(targetItem.id) },
					onManage = onManageCategories,
				)
			}
		}
	} else {
		DockedShelfCategoryTabs(
			items = items,
			labels = labels,
			selectedIndex = selectedIndex.coerceIn(0, items.lastIndex),
			pagerPositionProvider = pagerPositionProvider,
			enabled = enabled,
			menuTabIndex = menuTabIndex,
			onSelectIndex = onSelectIndex,
			onOpenMenu = { menuTabIndex = it },
			onDismissMenu = { menuTabIndex = null },
			onEditCategory = onEditCategory,
			onDeleteCategory = onDeleteCategory,
			onHideCategory = onHideCategory,
			onManageCategories = onManageCategories,
		)
	}
}

private fun FavouriteTabModel.isCustomOrAll(): Boolean =
	id != FavouritesContainerViewModel.ID_LOCAL &&
		id != FavouritesContainerViewModel.ID_BOOKMARKS &&
		id != FavouritesContainerViewModel.ID_TRACKING

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DockedShelfCategoryTabs(
	items: List<FavouriteTabModel>,
	labels: List<String>,
	selectedIndex: Int,
	pagerPositionProvider: () -> Float,
	enabled: Boolean,
	menuTabIndex: Int?,
	onSelectIndex: (Int) -> Unit,
	onOpenMenu: (Int) -> Unit,
	onDismissMenu: () -> Unit,
	onEditCategory: (Long) -> Unit,
	onDeleteCategory: (Long) -> Unit,
	onHideCategory: (Long) -> Unit,
	onManageCategories: () -> Unit,
) {
	val cs = MaterialTheme.colorScheme
	val haptic = LocalHapticFeedback.current
	val density = LocalDensity.current
	val scrollState = rememberScrollState()
	val tabLefts = remember(items.size) { IntArray(items.size) }
	val tabWidths = remember(items.size) { IntArray(items.size) }
	val interactionSources = remember(items.size) { List(items.size) { MutableInteractionSource() } }

	val tabFillColor = cs.surfaceContainerLow
	val strokeColor = cs.outlineVariant.copy(alpha = 0.65f)
	val activeTextColor = cs.onSurface
	val inactiveTextColor = cs.onSurfaceVariant.copy(alpha = 0.78f)
	val baseTextStyle = MaterialTheme.typography.titleSmall
	val tabTextStyle = remember(baseTextStyle) {
		baseTextStyle.copy(fontWeight = FontWeight.Medium)
	}

	val topInsetPx = with(density) { 6.dp.toPx() }
	val topRadiusPx = with(density) { 12.dp.toPx() }
	val bottomFilletPx = with(density) { 10.dp.toPx() }
	val strokePx = with(density) { 1.dp.toPx() }
	val edgeFadePx = with(density) { 24.dp.toPx() }
	val sidePadPx = with(density) { 14.dp.roundToPx() }
	val fillPath = remember { Path() }
	val borderPath = remember { Path() }

	LaunchedEffect(selectedIndex, items.size) {
		if (selectedIndex in tabLefts.indices && scrollState.viewportSize > 0) {
			val center = tabLefts[selectedIndex] + tabWidths[selectedIndex] / 2
			val desired = (center - scrollState.viewportSize / 2).coerceIn(0, scrollState.maxValue)
			scrollState.animateScrollTo(desired)
		}
	}

	BoxWithConstraints(
		modifier = Modifier
			.fillMaxWidth()
			.height(46.dp)
			.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
			.drawWithContent {
				drawContent()
				val fadeW = edgeFadePx.coerceAtMost(size.width * 0.25f)
				if (scrollState.canScrollBackward && fadeW > 0f) {
					drawRect(
						brush = Brush.horizontalGradient(
							colors = listOf(Color.Transparent, Color.Black),
							startX = 0f,
							endX = fadeW,
						),
						topLeft = Offset.Zero,
						size = Size(fadeW, size.height),
						blendMode = BlendMode.DstIn,
					)
				}
				if (scrollState.canScrollForward && fadeW > 0f) {
					drawRect(
						brush = Brush.horizontalGradient(
							colors = listOf(Color.Black, Color.Transparent),
							startX = size.width - fadeW,
							endX = size.width,
						),
						topLeft = Offset(size.width - fadeW, 0f),
						size = Size(fadeW, size.height),
						blendMode = BlendMode.DstIn,
					)
				}
			},
	) {
		val viewportWidthPx = constraints.maxWidth
		Layout(
			modifier = Modifier
				.fillMaxWidth()
				.height(46.dp)
				.horizontalScroll(scrollState)
				.drawBehind {
					if (items.isEmpty()) return@drawBehind
					val maxIdx = (items.size - 1).coerceAtLeast(0)
					val pos = pagerPositionProvider().coerceIn(0f, maxIdx.toFloat())
					val i0 = floor(pos).toInt().coerceIn(0, maxIdx)
					val i1 = ceil(pos).toInt().coerceIn(0, maxIdx)
					val frac = pos - i0
					val l0 = tabLefts[i0].toFloat()
					val l1 = tabLefts[i1].toFloat()
					val w0 = tabWidths[i0].toFloat()
					val w1 = tabWidths[i1].toFloat()
					if (w0 <= 0f || w1 <= 0f) return@drawBehind

					val rawLeft = l0 + (l1 - l0) * frac
					val drawW = w0 + (w1 - w0) * frac
					val tabLeft = if (layoutDirection == LayoutDirection.Rtl) {
						size.width - rawLeft - drawW
					} else {
						rawLeft
					}
					val tabRight = tabLeft + drawW
					val bottomY = size.height
					val strokeY = bottomY - strokePx * 0.5f
					val topY = topInsetPx.coerceAtMost(bottomY - 4f)
					val rTop = topRadiusPx.coerceAtMost((drawW * 0.45f).coerceAtLeast(1f))
					val availH = (bottomY - topY - rTop).coerceAtLeast(0f)
					val rBotL = bottomFilletPx.coerceAtMost(availH).coerceAtMost(tabLeft.coerceAtLeast(0f))
					val rBotR = bottomFilletPx.coerceAtMost(availH).coerceAtMost((size.width - tabRight).coerceAtLeast(0f))

					// 1. Fill raised folder tab (merges seamlessly into the grid surface below)
					fillPath.reset()
					fillPath.moveTo(tabLeft - rBotL, bottomY)
					fillPath.quadraticTo(tabLeft, bottomY, tabLeft, bottomY - rBotL)
					fillPath.lineTo(tabLeft, topY + rTop)
					fillPath.quadraticTo(tabLeft, topY, tabLeft + rTop, topY)
					fillPath.lineTo(tabRight - rTop, topY)
					fillPath.quadraticTo(tabRight, topY, tabRight, topY + rTop)
					fillPath.lineTo(tabRight, bottomY - rBotR)
					fillPath.quadraticTo(tabRight, bottomY, tabRight + rBotR, bottomY)
					fillPath.close()
					drawPath(path = fillPath, color = tabFillColor)

					// 2. Continuous hairline border: baseline -> concave fillet -> tab top -> concave fillet -> baseline
					borderPath.reset()
					borderPath.moveTo(0f, strokeY)
					if (tabLeft - rBotL > 0f) {
						borderPath.lineTo(tabLeft - rBotL, strokeY)
					}
					borderPath.quadraticTo(tabLeft, strokeY, tabLeft, strokeY - rBotL)
					borderPath.lineTo(tabLeft, topY + rTop)
					borderPath.quadraticTo(tabLeft, topY, tabLeft + rTop, topY)
					borderPath.lineTo(tabRight - rTop, topY)
					borderPath.quadraticTo(tabRight, topY, tabRight, topY + rTop)
					borderPath.lineTo(tabRight, strokeY - rBotR)
					borderPath.quadraticTo(tabRight, strokeY, tabRight + rBotR, strokeY)
					if (tabRight + rBotR < size.width) {
						borderPath.lineTo(size.width, strokeY)
					}
					drawPath(
						path = borderPath,
						color = strokeColor,
						style = Stroke(
							width = strokePx,
							cap = StrokeCap.Round,
							join = StrokeJoin.Round,
						),
					)
				},
			content = {
				items.forEachIndexed { index, item ->
					Box(
						contentAlignment = Alignment.Center,
						modifier = Modifier
							.padding(top = 6.dp)
							.heightIn(min = 40.dp)
							.widthIn(min = 52.dp)
							.combinedClickable(
								enabled = enabled,
								interactionSource = interactionSources[index],
								indication = null,
								onLongClick = if (item.isCustomOrAll()) {
									{
										haptic.performHapticFeedback(HapticFeedbackType.LongPress)
										onOpenMenu(index)
									}
								} else {
									null
								},
								onClick = {
									if (index != selectedIndex) {
										haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
										onSelectIndex(index)
									}
								},
							)
							.padding(horizontal = 18.dp),
					) {
						BasicText(
							text = labels[index],
							style = tabTextStyle,
							color = {
								val progress = (1f - abs(pagerPositionProvider() - index)).coerceIn(0f, 1f)
								lerp(inactiveTextColor, activeTextColor, progress)
							},
							maxLines = 1,
							softWrap = false,
							overflow = TextOverflow.Ellipsis,
						)
						if (menuTabIndex == index) {
							CategoryTabContextMenu(
								expanded = true,
								categoryId = item.id,
								onDismiss = onDismissMenu,
								onEdit = { onEditCategory(item.id) },
								onDelete = { onDeleteCategory(item.id) },
								onHide = { onHideCategory(item.id) },
								onManage = onManageCategories,
							)
						}
					}
				}
			},
		) { measurables, constraints ->
			val count = measurables.size
			if (count == 0) {
				return@Layout layout(0, 0) {}
			}
			val childConstraints = Constraints(
				minWidth = 0,
				maxWidth = Constraints.Infinity,
				minHeight = constraints.minHeight,
				maxHeight = constraints.maxHeight,
			)
			val placeables = measurables.map { it.measure(childConstraints) }
			val height = placeables.maxOfOrNull { it.height } ?: constraints.minHeight
			var x = sidePadPx
			placeables.forEachIndexed { idx, p ->
				tabLefts[idx] = x
				tabWidths[idx] = p.width
				x += p.width
			}
			val contentWidth = x + sidePadPx
			val totalWidth = max(contentWidth, viewportWidthPx)
			layout(totalWidth, height) {
				placeables.forEachIndexed { idx, p ->
					val y = ((height - p.height) * 0.5f).roundToInt()
					p.placeRelative(tabLefts[idx], y)
				}
			}
		}
	}
}

@Composable
private fun CategoryTabContextMenu(
	expanded: Boolean,
	categoryId: Long,
	onDismiss: () -> Unit,
	onEdit: () -> Unit,
	onDelete: () -> Unit,
	onHide: () -> Unit,
	onManage: () -> Unit,
) {
	DropdownMenu(
		expanded = expanded,
		onDismissRequest = onDismiss,
	) {
		if (categoryId == NO_ID) {
			DropdownMenuItem(
				text = { Text(stringResource(R.string.hide)) },
				leadingIcon = { Icon(painterResource(R.drawable.ic_eye_off), contentDescription = null) },
				onClick = {
					onDismiss()
					onHide()
				},
			)
			DropdownMenuItem(
				text = { Text(stringResource(R.string.manage)) },
				leadingIcon = { Icon(painterResource(R.drawable.ic_list_group), contentDescription = null) },
				onClick = {
					onDismiss()
					onManage()
				},
			)
		} else {
			DropdownMenuItem(
				text = { Text(stringResource(R.string.edit_category)) },
				leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
				onClick = {
					onDismiss()
					onEdit()
				},
			)
			DropdownMenuItem(
				text = { Text(stringResource(R.string.delete)) },
				leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
				onClick = {
					onDismiss()
					onDelete()
				},
			)
			DropdownMenuItem(
				text = { Text(stringResource(R.string.hide)) },
				leadingIcon = { Icon(painterResource(R.drawable.ic_eye_off), contentDescription = null) },
				onClick = {
					onDismiss()
					onHide()
				},
			)
		}
	}
}
