package org.koitharu.kotatsu.tracker.ui.feed

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp as lerpFloat
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.util.ext.getDisplayMessage
import org.koitharu.kotatsu.core.util.ext.getQuantityStringSafe
import org.koitharu.kotatsu.core.util.ext.mangaSourceExtra
import org.koitharu.kotatsu.list.domain.ListFilterOption
import org.koitharu.kotatsu.list.ui.model.EmptyState
import org.koitharu.kotatsu.list.ui.model.ErrorState
import org.koitharu.kotatsu.list.ui.model.ListHeader
import org.koitharu.kotatsu.list.ui.model.ListModel
import org.koitharu.kotatsu.list.ui.model.LoadingFooter
import org.koitharu.kotatsu.list.ui.model.LoadingState
import org.koitharu.kotatsu.list.ui.model.QuickFilter
import org.koitharu.kotatsu.tracker.ui.feed.model.FeedItem
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh

interface FeedActions {
	fun onRefresh()
	fun onFilterOptionClick(option: ListFilterOption)
	fun onToggleUnreadOnly()
	fun onClearFiltersClick()
	fun onItemClick(item: FeedItem)
	fun onReadClick(item: FeedItem)
	fun onToggleExpand(item: FeedItem)
	fun onSwipeMarkRead(item: FeedItem)
	fun onSwipeRemove(item: FeedItem)
	fun onRequestMoreItems()
}

private val OuterCorner = 24.dp
private val InnerCorner = 4.dp
private val JoinedGap = 2.dp
private val GroupBottomGap = 12.dp
private val PullActivationThreshold = 48.dp
private val PullIndicatorRestingBottom = 134.dp

private val SwipeDeleteBg = Color(0xFFD32F2F)
private val SwipeReadBg = Color(0xFF1976D2)
private val SwipeDisabledBg = Color(0xFF757575)
private val SwipeDisabledIconTint = Color(0xFFE0E0E0)

private const val SWIPE_COMMIT_THRESHOLD = 0.36f
private const val SWIPE_REJECT_RUBBER_LIMIT = 0.16f
private const val PAGINATION_PREFETCH_DISTANCE = 4

@Composable
fun FeedScreen(
	listState: LazyListState,
	items: List<ListModel>,
	isRunning: Boolean,
	isUnreadOnly: Boolean,
	unreadCount: Int,
	lastUpdateTimeMillis: Long,
	undoEpoch: Int,
	canLoadMore: Boolean,
	startInset: Dp,
	endInset: Dp,
	bottomInset: Dp,
	imageLoader: ImageLoader,
	actions: FeedActions,
) {
	val context = LocalContext.current
	val density = LocalDensity.current
	val pullRefreshState = rememberPullToRefreshState()
	val indicatorState = remember(pullRefreshState) {
		object : PullToRefreshState by pullRefreshState {
			override val distanceFraction: Float
				get() {
					val f = pullRefreshState.distanceFraction
					return if (f <= 1f) f else 1f + 0.24f * tanh((f - 1f) * 1.2f)
				}
		}
	}

	var viewportHeightPx by remember { mutableIntStateOf(0) }
	val shouldLoadMore by remember(listState, items, canLoadMore) {
		derivedStateOf {
			if (!canLoadMore || items.isEmpty()) return@derivedStateOf false
			val layoutInfo = listState.layoutInfo
			val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
			lastVisible >= layoutInfo.totalItemsCount - 1 - PAGINATION_PREFETCH_DISTANCE
		}
	}
	LaunchedEffect(shouldLoadMore, items.size) {
		if (shouldLoadMore) {
			actions.onRequestMoreItems()
		}
	}

	val startPad = startInset + 12.dp
	val endPad = endInset + 12.dp
	val stateMinHeight = if (viewportHeightPx > 0) {
		with(density) { (viewportHeightPx * 0.65f).toDp() }
	} else {
		320.dp
	}

	PullToRefreshBox(
		isRefreshing = isRunning,
		onRefresh = actions::onRefresh,
		state = pullRefreshState,
		threshold = PullActivationThreshold,
		indicator = {
			PullToRefreshDefaults.LoadingIndicator(
				state = indicatorState,
				isRefreshing = isRunning,
				maxDistance = PullIndicatorRestingBottom,
				modifier = Modifier.align(Alignment.TopCenter),
			)
		},
		modifier = Modifier
			.fillMaxSize()
			.onSizeChanged { viewportHeightPx = it.height },
	) {
		LazyColumn(
			state = listState,
			contentPadding = PaddingValues(top = 8.dp, bottom = bottomInset + 16.dp),
			modifier = Modifier.fillMaxSize(),
		) {
			items(
				count = items.size,
				key = { index -> feedItemKey(items[index], index) },
				contentType = { index -> feedContentType(items[index]) },
			) { index ->
				when (val model = items[index]) {
					is QuickFilter -> FeedQuickFilterRow(
						filter = model,
						isUnreadOnly = isUnreadOnly,
						unreadCount = unreadCount,
						startPadding = startPad,
						endPadding = endPad,
						onToggleUnread = actions::onToggleUnreadOnly,
						onOptionClick = actions::onFilterOptionClick,
					)

					is FeedUpdatedBar -> Box(
						modifier = Modifier
							.fillMaxWidth()
							.padding(start = startPad, end = endPad, top = 4.dp, bottom = 4.dp),
						contentAlignment = Alignment.Center,
					) {
						FeedUpdatedPill(
							isRunning = isRunning,
							lastUpdateTimeMillis = lastUpdateTimeMillis,
						)
					}

					is ListHeader -> {
						val title = remember(context, model) { model.getText(context)?.toString().orEmpty() }
						Text(
							text = title,
							style = MaterialTheme.typography.titleSmall,
							fontWeight = FontWeight.SemiBold,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
							modifier = Modifier
								.fillMaxWidth()
								.padding(start = startPad + 8.dp, end = endPad + 8.dp, top = 8.dp, bottom = 8.dp),
						)
					}

					is FeedItem -> {
						val bottomGap = when (model.groupPosition) {
							FeedItem.GroupPosition.FIRST, FeedItem.GroupPosition.MIDDLE -> JoinedGap
							FeedItem.GroupPosition.SINGLE, FeedItem.GroupPosition.LAST -> GroupBottomGap
						}
						FeedEntryRow(
							item = model,
							undoEpoch = undoEpoch,
							imageLoader = imageLoader,
							actions = actions,
							modifier = Modifier
								.padding(start = startPad, end = endPad, bottom = bottomGap)
								.animateItem(
									fadeInSpec = spring(stiffness = Spring.StiffnessMedium),
									placementSpec = spring(
										dampingRatio = Spring.DampingRatioNoBouncy,
										stiffness = 950f,
									),
									fadeOutSpec = tween(durationMillis = 80),
								),
						)
					}

					is LoadingState -> Box(
						modifier = Modifier
							.fillMaxWidth()
							.defaultMinSize(minHeight = stateMinHeight),
						contentAlignment = Alignment.Center,
					) {
						LoadingIndicator()
					}

					is EmptyState -> FeedEmptyState(
						state = model,
						isRunning = isRunning,
						onActionClick = {
							if (model.actionStringRes == R.string.show_all) {
								actions.onClearFiltersClick()
							} else {
								actions.onRefresh()
							}
						},
						modifier = Modifier
							.fillMaxWidth()
							.defaultMinSize(minHeight = stateMinHeight)
							.padding(start = startPad, end = endPad),
					)

					is ErrorState -> Box(
						modifier = Modifier
							.fillMaxWidth()
							.defaultMinSize(minHeight = stateMinHeight)
							.padding(horizontal = 24.dp),
						contentAlignment = Alignment.Center,
					) {
						Text(
							text = model.exception.getDisplayMessage(context.resources),
							style = MaterialTheme.typography.bodyMedium,
							color = MaterialTheme.colorScheme.error,
							textAlign = TextAlign.Center,
						)
					}

					is LoadingFooter -> Box(
						modifier = Modifier
							.fillMaxWidth()
							.padding(vertical = 16.dp),
						contentAlignment = Alignment.Center,
					) {
						LoadingIndicator()
					}
				}
			}
		}
	}
}

private fun feedItemKey(model: ListModel, index: Int): Any = when (model) {
	is QuickFilter -> "quick_filter"
	is FeedUpdatedBar -> "updated_pill"
	is ListHeader -> "hdr:${model.hashCode()}:$index"
	is FeedItem -> model.id
	is LoadingState -> "state_loading"
	is EmptyState -> "state_empty"
	is ErrorState -> "state_error"
	is LoadingFooter -> "footer_loading"
	else -> "other:$index"
}

private fun feedContentType(model: ListModel): String = when (model) {
	is QuickFilter -> "quick_filter"
	is FeedUpdatedBar -> "updated_pill"
	is ListHeader -> "header"
	is FeedItem -> "feed_item"
	is LoadingState, is EmptyState, is ErrorState -> "state"
	is LoadingFooter -> "footer"
	else -> "other"
}

@Composable
private fun FeedQuickFilterRow(
	filter: QuickFilter,
	isUnreadOnly: Boolean,
	unreadCount: Int,
	startPadding: Dp,
	endPadding: Dp,
	onToggleUnread: () -> Unit,
	onOptionClick: (ListFilterOption) -> Unit,
) {
	val context = LocalContext.current
	val maxAllowedWidth = LocalConfiguration.current.screenWidthDp.dp
	LazyRow(
		contentPadding = PaddingValues(start = startPadding, end = endPadding, top = 2.dp, bottom = 6.dp),
		horizontalArrangement = Arrangement.spacedBy(8.dp),
		modifier = Modifier
			.widthIn(max = maxAllowedWidth)
			.fillMaxWidth(),
	) {
		item(key = "unread_chip") {
			val label = if (unreadCount > 0) {
				"${stringResource(R.string.feed_unread_only)} ($unreadCount)"
			} else {
				stringResource(R.string.feed_unread_only)
			}
			FilterChip(
				selected = isUnreadOnly,
				onClick = onToggleUnread,
				label = { Text(label, maxLines = 1) },
				shape = CircleShape,
				colors = FilterChipDefaults.filterChipColors(
					containerColor = MaterialTheme.colorScheme.surfaceContainer,
					selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
					selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
				),
				border = null,
			)
		}
		items(filter.items.size, key = { "chip_$it" }) { i ->
			val chip = filter.items[i]
			val option = chip.data as? ListFilterOption ?: return@items
			val title = chip.title?.toString()
				?: if (chip.titleResId != 0) context.getString(chip.titleResId) else ""
			if (title.isBlank()) return@items
			FilterChip(
				selected = chip.isChecked,
				onClick = { onOptionClick(option) },
				label = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
				shape = CircleShape,
				colors = FilterChipDefaults.filterChipColors(
					containerColor = MaterialTheme.colorScheme.surfaceContainer,
					selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
					selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
				),
				border = null,
			)
		}
	}
}

@Composable
private fun FeedUpdatedPill(
	isRunning: Boolean,
	lastUpdateTimeMillis: Long,
) {
	val colors = MaterialTheme.colorScheme
	var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
	LaunchedEffect(lastUpdateTimeMillis, isRunning) {
		nowMillis = System.currentTimeMillis()
		while (!isRunning && lastUpdateTimeMillis > 0L) {
			delay(30_000L)
			nowMillis = System.currentTimeMillis()
		}
	}

	val labelText = when {
		isRunning -> stringResource(R.string.feed_updating)
		lastUpdateTimeMillis > 0L -> {
			val diff = (nowMillis - lastUpdateTimeMillis).coerceAtLeast(0L)
			when {
				diff < DateUtils.MINUTE_IN_MILLIS -> stringResource(R.string.feed_updated_just_now)
				diff < DateUtils.HOUR_IN_MILLIS -> stringResource(
					R.string.feed_updated_minutes_ago,
					(diff / DateUtils.MINUTE_IN_MILLIS).toInt(),
				)

				diff < DateUtils.DAY_IN_MILLIS -> stringResource(
					R.string.feed_updated_hours_ago,
					(diff / DateUtils.HOUR_IN_MILLIS).toInt(),
				)

				diff < 2 * DateUtils.DAY_IN_MILLIS -> stringResource(R.string.feed_updated_yesterday)
				else -> {
					val rel = DateUtils.getRelativeTimeSpanString(
						lastUpdateTimeMillis,
						nowMillis,
						DateUtils.DAY_IN_MILLIS,
						DateUtils.FORMAT_ABBREV_RELATIVE,
					).toString()
					stringResource(R.string.feed_updated_ago, rel)
				}
			}
		}

		else -> stringResource(R.string.feed_never_updated)
	}

	Surface(
		shape = CircleShape,
		color = colors.surfaceContainer,
	) {
		Text(
			text = labelText,
			style = MaterialTheme.typography.labelMedium,
			fontWeight = FontWeight.Medium,
			color = colors.onSurfaceVariant,
			maxLines = 1,
			modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
		)
	}
}

@Composable
private fun FeedEntryRow(
	item: FeedItem,
	undoEpoch: Int,
	imageLoader: ImageLoader,
	actions: FeedActions,
	modifier: Modifier = Modifier,
) {
	val colors = MaterialTheme.colorScheme
	val density = LocalDensity.current
	val scope = rememberCoroutineScope()
	val currentItem by rememberUpdatedState(item)
	val currentActions by rememberUpdatedState(actions)

	var rowWidthPx by remember { mutableIntStateOf(0) }
	val rawDragX = remember { Animatable(0f) }
	var wasUnreadAtDragStart by remember { mutableStateOf(item.isNew) }
	var isDismissed by remember { mutableStateOf(false) }

	val swipeSettleSpec = remember { spring<Float>(dampingRatio = 0.76f, stiffness = 560f) }
	var seenUndoEpoch by remember { mutableIntStateOf(undoEpoch) }
	LaunchedEffect(undoEpoch) {
		if (undoEpoch != seenUndoEpoch) {
			seenUndoEpoch = undoEpoch
			if (isDismissed || rawDragX.value != 0f) {
				isDismissed = false
				rawDragX.animateTo(0f, swipeSettleSpec)
			}
		}
	}

	val deletePainter = painterResource(R.drawable.ic_delete)
	val readPainter = painterResource(R.drawable.ic_eye_check)

	val detachThresholdPx = with(density) { 44.dp.toPx() }
	val detachFraction by remember(detachThresholdPx) {
		derivedStateOf {
			val dx = computeEffectiveDx(rawDragX.value, rowWidthPx, wasUnreadAtDragStart, isDismissed)
			if (rowWidthPx > 0) (abs(dx) / detachThresholdPx).coerceIn(0f, 1f) else 0f
		}
	}
	val detachedSeam = with(density) {
		lerpFloat(InnerCorner.toPx(), OuterCorner.toPx(), detachFraction).toDp()
	}.coerceAtLeast(0.dp)

	val targetTopCorner = if (
		item.groupPosition == FeedItem.GroupPosition.SINGLE || item.groupPosition == FeedItem.GroupPosition.FIRST
	) {
		OuterCorner
	} else {
		detachedSeam
	}
	val targetBottomCorner = if (
		item.groupPosition == FeedItem.GroupPosition.SINGLE || item.groupPosition == FeedItem.GroupPosition.LAST
	) {
		OuterCorner
	} else {
		detachedSeam
	}
	val topCorner by animateDpAsState(targetTopCorner, label = "feedTopCorner")
	val bottomCorner by animateDpAsState(targetBottomCorner, label = "feedBottomCorner")
	val rowShape = RoundedCornerShape(
		topStart = topCorner.coerceAtLeast(0.dp),
		topEnd = topCorner.coerceAtLeast(0.dp),
		bottomStart = bottomCorner.coerceAtLeast(0.dp),
		bottomEnd = bottomCorner.coerceAtLeast(0.dp),
	)

	Box(
		modifier = modifier
			.fillMaxWidth()
			.onSizeChanged { rowWidthPx = it.width }
			.drawBehind {
				val dx = computeEffectiveDx(rawDragX.value, rowWidthPx, wasUnreadAtDragStart, isDismissed)
				if (dx == 0f || isDismissed) return@drawBehind
				val isReadSwipe = dx < 0f
				val isAlreadyRead = isReadSwipe && !wasUnreadAtDragStart
				val bgColor = when {
					isAlreadyRead -> SwipeDisabledBg
					isReadSwipe -> SwipeReadBg
					else -> SwipeDeleteBg
				}
				val gapPx = 4.dp.toPx()
				val left = if (isReadSwipe) (size.width + dx + gapPx).coerceAtMost(size.width) else 0f
				val right = if (isReadSwipe) size.width else (dx - gapPx).coerceIn(0f, size.width)
				val revealedWidth = right - left
				if (revealedWidth <= 2f) return@drawBehind

				val pillRadius = minOf(size.height / 2f, revealedWidth / 2f)
				drawRoundRect(
					color = bgColor,
					topLeft = Offset(left, 0f),
					size = Size(revealedWidth, size.height),
					cornerRadius = CornerRadius(pillRadius, pillRadius),
				)

				val iconBasePx = 22.dp.toPx()
				if (revealedWidth >= iconBasePx * 0.9f) {
					val progress = (abs(dx) / (size.width * SWIPE_COMMIT_THRESHOLD)).coerceIn(0f, 1f)
					val cx = (left + right) / 2f
					val cy = size.height / 2f
					val drawSize = iconBasePx * lerpFloat(0.76f, 1f, progress)
					val alpha = (progress * 1.8f).coerceIn(0f, 1f)
					val tint = if (isAlreadyRead) SwipeDisabledIconTint else Color.White
					val painter = if (isReadSwipe) readPainter else deletePainter
					translate(left = cx - drawSize / 2f, top = cy - drawSize / 2f) {
						with(painter) {
							draw(
								size = Size(drawSize, drawSize),
								alpha = alpha,
								colorFilter = ColorFilter.tint(tint),
							)
						}
					}
				}
			}
			.pointerInput(Unit) {
				val velocityTracker = VelocityTracker()
				detectHorizontalDragGestures(
					onDragStart = {
						if (isDismissed) return@detectHorizontalDragGestures
						velocityTracker.resetTracking()
						wasUnreadAtDragStart = currentItem.isNew
					},
					onHorizontalDrag = { change, dragAmount ->
						if (isDismissed) return@detectHorizontalDragGestures
						change.consume()
						velocityTracker.addPosition(change.uptimeMillis, change.position)
						scope.launch { rawDragX.snapTo(rawDragX.value + dragAmount) }
					},
					onDragCancel = {
						scope.launch { rawDragX.animateTo(0f, swipeSettleSpec) }
					},
					onDragEnd = {
						val width = rowWidthPx
						val dx = rawDragX.value
						val vx = velocityTracker.calculateVelocity().x.coerceIn(-5000f, 5000f)
						if (width > 0 && dx <= -SWIPE_COMMIT_THRESHOLD * width && wasUnreadAtDragStart) {
							currentActions.onSwipeMarkRead(currentItem)
							scope.launch { rawDragX.animateTo(0f, swipeSettleSpec, initialVelocity = vx * 0.35f) }
						} else if (width > 0 && dx >= SWIPE_COMMIT_THRESHOLD * width) {
							val remaining = (width - dx).coerceAtLeast(0f)
							val speedPxPerSec = maxOf(vx, width * 4.2f)
							val exitDurationMs = ((remaining / speedPxPerSec) * 1000f).roundToInt().coerceIn(70, 145)
							scope.launch {
								if (remaining > 1f) {
									rawDragX.animateTo(
										targetValue = width.toFloat(),
										animationSpec = tween(durationMillis = exitDurationMs, easing = FastOutLinearInEasing),
									)
								}
								isDismissed = true
								currentActions.onSwipeRemove(currentItem)
							}
						} else {
							scope.launch { rawDragX.animateTo(0f, swipeSettleSpec, initialVelocity = vx * 0.4f) }
						}
					},
				)
			},
	) {
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.defaultMinSize(minHeight = 76.dp)
				.graphicsLayer {
					translationX = computeEffectiveDx(rawDragX.value, rowWidthPx, wasUnreadAtDragStart, isDismissed)
					alpha = if (isDismissed) 0f else 1f
				}
				.clip(rowShape)
				.background(colors.surfaceContainer)
				.clickable { actions.onReadClick(item) }
				.padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
			verticalAlignment = Alignment.Top,
		) {
			FeedCover(
				item = item,
				imageLoader = imageLoader,
				modifier = Modifier
					.clip(RoundedCornerShape(12.dp))
					.clickable { actions.onItemClick(item) },
			)
			Column(
				modifier = Modifier
					.weight(1f)
					.padding(start = 14.dp)
					.align(Alignment.CenterVertically),
			) {
				Text(
					text = item.title,
					style = MaterialTheme.typography.titleSmall,
					fontWeight = if (item.isNew) FontWeight.SemiBold else FontWeight.Medium,
					color = colors.onSurface,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
					modifier = Modifier
						.clip(RoundedCornerShape(4.dp))
						.clickable { actions.onItemClick(item) },
				)
				Spacer(Modifier.height(3.dp))
				FeedChaptersBlock(
					item = item,
					onToggleExpand = { actions.onToggleExpand(item) },
				)
			}
		}
	}
}

private fun computeEffectiveDx(
	dx: Float,
	widthPx: Int,
	wasUnread: Boolean,
	dismissed: Boolean,
): Float {
	if (dismissed || widthPx <= 0) return dx
	if (dx < 0f && !wasUnread) {
		val maxPull = widthPx * SWIPE_REJECT_RUBBER_LIMIT
		return -maxPull * tanh((-dx) / (maxPull * 1.4f))
	}
	return dx
}

@Composable
private fun FeedCover(
	item: FeedItem,
	imageLoader: ImageLoader,
	modifier: Modifier = Modifier,
) {
	val context = LocalContext.current
	val sizePx = with(LocalDensity.current) { 52.dp.roundToPx() }
	AsyncImage(
		model = remember(item.manga.id, item.imageUrl) {
			ImageRequest.Builder(context)
				.data(item.imageUrl)
				.size(sizePx)
				.mangaSourceExtra(item.manga.source)
				.build()
		},
		imageLoader = imageLoader,
		contentDescription = null,
		contentScale = ContentScale.Crop,
		modifier = modifier
			.size(52.dp)
			.background(MaterialTheme.colorScheme.surfaceContainerHighest),
	)
}

@Composable
private fun FeedChaptersBlock(
	item: FeedItem,
	onToggleExpand: () -> Unit,
) {
	val context = LocalContext.current
	val colors = MaterialTheme.colorScheme
	val chapters = item.chapters

	when {
		chapters.size == 1 -> {
			Row(
				modifier = Modifier.padding(vertical = 2.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				if (item.isNew) {
					Box(
						modifier = Modifier
							.padding(end = 6.dp)
							.size(7.dp)
							.clip(CircleShape)
							.background(colors.primary),
					)
				}
				Text(
					text = chapters[0],
					style = MaterialTheme.typography.bodyMedium,
					color = colors.onSurfaceVariant,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}
		}

		chapters.isEmpty() -> {
			val summaryText = remember(context, item.count) {
				context.resources.getQuantityStringSafe(R.plurals.new_chapters, item.count, item.count)
			}
			Row(
				modifier = Modifier.padding(vertical = 2.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				if (item.isNew) {
					Box(
						modifier = Modifier
							.padding(end = 6.dp)
							.size(7.dp)
							.clip(CircleShape)
							.background(colors.primary),
					)
				}
				Text(
					text = summaryText,
					style = MaterialTheme.typography.bodyMedium,
					color = if (item.isNew) colors.primary else colors.onSurfaceVariant,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}
		}

		else -> {
			val summaryText = remember(context, item.count) {
				context.resources.getQuantityStringSafe(R.plurals.new_chapters, item.count, item.count)
			}
			val chevronRotation by animateFloatAsState(
				targetValue = if (item.isExpanded) 180f else 0f,
				label = "expandChevron",
			)
			Column {
				Row(
					modifier = Modifier
						.clip(RoundedCornerShape(8.dp))
						.clickable(onClick = onToggleExpand)
						.padding(vertical = 2.dp, horizontal = 2.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					if (item.isNew) {
						Box(
							modifier = Modifier
								.padding(end = 6.dp)
								.size(7.dp)
								.clip(CircleShape)
								.background(colors.primary),
						)
					}
					Text(
						text = summaryText,
						style = MaterialTheme.typography.bodyMedium,
						fontWeight = FontWeight.Medium,
						color = if (item.isNew) colors.primary else colors.onSurfaceVariant,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
					Spacer(Modifier.width(4.dp))
					Icon(
						painter = painterResource(R.drawable.ic_expand_more),
						contentDescription = null,
						tint = colors.onSurfaceVariant,
						modifier = Modifier
							.size(18.dp)
							.rotate(chevronRotation),
					)
				}
				AnimatedVisibility(
					visible = item.isExpanded,
					enter = expandVertically() + fadeIn(),
					exit = shrinkVertically() + fadeOut(),
				) {
					Column(
						modifier = Modifier.padding(top = 4.dp),
						verticalArrangement = Arrangement.spacedBy(2.dp),
					) {
						chapters.forEach { chapterName ->
							Text(
								text = "• $chapterName",
								style = MaterialTheme.typography.bodySmall,
								color = colors.onSurfaceVariant,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
						}
					}
				}
			}
		}
	}
}

@Composable
private fun FeedEmptyState(
	state: EmptyState,
	isRunning: Boolean,
	onActionClick: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val colors = MaterialTheme.colorScheme
	Column(
		modifier = modifier.padding(horizontal = 32.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.Center,
	) {
		if (state.icon != 0) {
			Icon(
				painter = painterResource(state.icon),
				contentDescription = null,
				tint = colors.onSurfaceVariant.copy(alpha = 0.6f),
				modifier = Modifier.size(56.dp),
			)
			Spacer(Modifier.height(16.dp))
		}
		if (state.textPrimary != 0) {
			Text(
				text = stringResource(state.textPrimary),
				style = MaterialTheme.typography.titleMedium,
				color = colors.onSurface,
				textAlign = TextAlign.Center,
			)
		}
		if (state.textSecondary != 0) {
			Spacer(Modifier.height(6.dp))
			Text(
				text = stringResource(state.textSecondary),
				style = MaterialTheme.typography.bodyMedium,
				color = colors.onSurfaceVariant,
				textAlign = TextAlign.Center,
			)
		}
		if (state.actionStringRes != 0) {
			Spacer(Modifier.height(18.dp))
			FilledTonalButton(
				onClick = onActionClick,
				enabled = !isRunning,
				shape = CircleShape,
			) {
				Text(stringResource(state.actionStringRes))
			}
		}
	}
}
