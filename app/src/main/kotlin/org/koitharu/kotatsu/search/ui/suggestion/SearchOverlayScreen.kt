package org.koitharu.kotatsu.search.ui.suggestion

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import coil3.ImageLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.compose.M3EActiveSearchBarHeight
import org.koitharu.kotatsu.core.ui.compose.M3EMergedSearchBar
import org.koitharu.kotatsu.search.ui.suggestion.model.SearchSuggestionItem
import kotlin.math.roundToInt

private val SearchOverlayMaxWidth = 840.dp
private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

/**
 * Full-screen Material 3 Expressive search overlay with zero-clip GPU Canvas hero morph:
 * the inactive static SearchBar pill glides and expands smoothly from its exact window bounds
 * into the active M3E pill bar using the exact static Home search bar color (`surfaceContainer`),
 * with synchronized hint cross-fade and active-bar translation so text never jumps.
 */
@Composable
fun SearchOverlayScreen(
	isOpen: Boolean,
	anchorBoundsInWindow: Rect?,
	query: String,
	hint: String,
	isIncognito: Boolean,
	suggestions: List<SearchSuggestionItem>,
	imageLoader: ImageLoader,
	listener: SearchSuggestionListener,
	onQueryChange: (String) -> Unit,
	onSubmit: (String) -> Unit,
	onRequestClose: () -> Unit,
	onMorphVisibleChanged: (Boolean) -> Unit,
	onFullyClosed: () -> Unit,
	onDeleteQuery: (String) -> Unit,
	onClearHistory: () -> Unit,
	onVoiceSearch: (() -> Unit)? = null,
) {
	val colors = MaterialTheme.colorScheme
	val density = LocalDensity.current
	val keyboard = LocalSoftwareKeyboardController.current
	val focusManager = LocalFocusManager.current
	val scope = rememberCoroutineScope()
	val focusRequester = remember { FocusRequester() }

	val openProgress = remember { Animatable(0f) }
	val bgReveal = remember { Animatable(0f) }
	val backProgress = remember { Animatable(0f) }
	var backSwipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
	var isRendered by remember { mutableStateOf(false) }
	var isMorphVisible by remember { mutableStateOf(false) }
	var isClosing by remember { mutableStateOf(false) }
	var overlayOriginInWindow by remember { mutableStateOf(Offset.Zero) }

	LaunchedEffect(isOpen) {
		if (isOpen) {
			isRendered = true
			isClosing = false
			backProgress.snapTo(0f)
			// Let the overlay finish initial composition & layout before swapping from the static bar.
			withFrameNanos { }
			withFrameNanos { }
			isMorphVisible = true
			onMorphVisibleChanged(true)
			coroutineScope {
				launch {
					openProgress.animateTo(
						targetValue = 1f,
						animationSpec = tween(durationMillis = 380, easing = EmphasizedDecelerate),
					)
				}
				launch {
					bgReveal.animateTo(
						targetValue = 1f,
						animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
					)
				}
			}
			runCatching { focusRequester.requestFocus() }
			keyboard?.show()
		} else if (isRendered) {
			isClosing = true
			keyboard?.hide()
			focusManager.clearFocus(force = true)
			coroutineScope {
				launch {
					openProgress.animateTo(
						targetValue = 0f,
						animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
					)
				}
				launch {
					bgReveal.animateTo(
						targetValue = 0f,
						animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
					)
				}
			}
			backProgress.snapTo(0f)
			isMorphVisible = false
			onMorphVisibleChanged(false)
			isRendered = false
			isClosing = false
			onFullyClosed()
		}
	}

	PredictiveBackHandler(enabled = isOpen && !isClosing) { progressFlow ->
		try {
			progressFlow.collect { event ->
				backSwipeEdge = event.swipeEdge
				backProgress.snapTo(event.progress)
			}
			onRequestClose()
		} catch (_: CancellationException) {
			scope.launch {
				backProgress.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 600f))
			}
		}
	}

	if (!isRendered) return

	val predictiveShape = remember { RoundedCornerShape(28.dp) }
	val predictiveShiftPx = with(density) { 16.dp.toPx() }
	val contentRisePx = with(density) { 14.dp.toPx() }
	val pillHeightPx = with(density) { M3EActiveSearchBarHeight.toPx() }
	val barHorizontalPadPx = with(density) { 12.dp.toPx() }
	val barTopPadPx = with(density) { 8.dp.toPx() }
	val maxColumnWidthPx = with(density) { SearchOverlayMaxWidth.toPx() }
	val startBgCornerPx = with(density) { 28.dp.toPx() }
	val topStatusInsetPx = WindowInsets.statusBars.getTop(density).toFloat()

	val hasAnchor = anchorBoundsInWindow != null && !anchorBoundsInWindow.isEmpty

	BoxWithConstraints(
		modifier = Modifier
			.fillMaxSize()
			.onGloballyPositioned { coords ->
				if (coords.isAttached) {
					val pos = coords.positionInWindow()
					if (pos != overlayOriginInWindow) {
						overlayOriginInWindow = pos
					}
				}
			}
			.graphicsLayer {
				val bp = backProgress.value.coerceIn(0f, 1f)
				val scale = 1f - bp * 0.08f
				scaleX = scale
				scaleY = scale
				val edgeSign = if (backSwipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
				translationX = edgeSign * predictiveShiftPx * bp
				alpha = 1f - bp * 0.12f
				if (bp > 0.001f) {
					shape = predictiveShape
					clip = true
				}
			}
			.clickable(
				interactionSource = remember { MutableInteractionSource() },
				indication = null,
				onClick = {},
			),
	) {
		val overlayWidthPx = constraints.maxWidth.toFloat()
		val colWidthPx = overlayWidthPx.coerceAtMost(maxColumnWidthPx)
		val colWidthDp = with(density) { colWidthPx.toDp() }
		val colLeftPx = (overlayWidthPx - colWidthPx) * 0.5f

		val targetPillLeft = colLeftPx + barHorizontalPadPx
		val targetPillRight = (colLeftPx + colWidthPx - barHorizontalPadPx).coerceAtLeast(targetPillLeft + 1f)
		val targetPillTop = topStatusInsetPx + barTopPadPx
		val targetPillBottom = targetPillTop + pillHeightPx

		val startPillLeft = if (hasAnchor) (anchorBoundsInWindow.left - overlayOriginInWindow.x) else targetPillLeft
		val startPillTop = if (hasAnchor) (anchorBoundsInWindow.top - overlayOriginInWindow.y) else targetPillTop
		val startPillRight = if (hasAnchor) (anchorBoundsInWindow.right - overlayOriginInWindow.x) else targetPillRight
		val startPillBottom = if (hasAnchor) (anchorBoundsInWindow.bottom - overlayOriginInWindow.y) else targetPillBottom

		val bgColor = colors.background
		// Exact same color as the static Home search bar (`colorSurfaceContainer`).
		val pillColor = colors.surfaceContainer

		// Layer 1 & 2a: GPU Canvas backdrop veil + expanding surface bloom + morphing hero pill.
		Canvas(modifier = Modifier.fillMaxSize()) {
			if (!isMorphVisible) return@Canvas
			val p = openProgress.value.coerceIn(0f, 1f)
			val b = bgReveal.value.coerceIn(0f, 1f)
			val smoothB = b * b * (3f - 2f * b)

			val veilAlpha = smoothB * 0.42f
			if (veilAlpha > 0.001f) {
				drawRect(color = bgColor.copy(alpha = veilAlpha))
			}

			val expandT = (b / 0.88f).coerceIn(0f, 1f)
			val easedExpand = 1f - (1f - expandT) * (1f - expandT) * (1f - expandT)
			val sheetLeft = lerp(startPillLeft, 0f, easedExpand)
			val sheetTop = lerp(startPillTop, 0f, easedExpand)
			val sheetRight = lerp(startPillRight, size.width, easedExpand)
			val sheetBottom = lerp(startPillBottom, size.height, easedExpand)
			val sheetRadius = lerp(startBgCornerPx, 0f, easedExpand)
			val sheetAlpha = (smoothB / 0.92f).coerceIn(0f, 1f)
			if (sheetAlpha > 0.001f) {
				drawRoundRect(
					color = bgColor.copy(alpha = sheetAlpha),
					topLeft = Offset(sheetLeft, sheetTop),
					size = Size(
						(sheetRight - sheetLeft).coerceAtLeast(0f),
						(sheetBottom - sheetTop).coerceAtLeast(0f),
					),
					cornerRadius = CornerRadius(sheetRadius, sheetRadius),
				)
			}

			if (smoothB > 0.85f) {
				val tailAlpha = ((smoothB - 0.85f) / 0.15f).coerceIn(0f, 1f)
				drawRect(color = bgColor.copy(alpha = tailAlpha))
			}

			val pillLeft = lerp(startPillLeft, targetPillLeft, p)
			val pillTop = lerp(startPillTop, targetPillTop, p)
			val pillRight = lerp(startPillRight, targetPillRight, p)
			val pillBottom = lerp(startPillBottom, targetPillBottom, p)
			val pillR = ((pillBottom - pillTop) * 0.5f).coerceAtLeast(0f)
			drawRoundRect(
				color = pillColor,
				topLeft = Offset(pillLeft, pillTop),
				size = Size(
					(pillRight - pillLeft).coerceAtLeast(0f),
					(pillBottom - pillTop).coerceAtLeast(0f),
				),
				cornerRadius = CornerRadius(pillR, pillR),
			)
		}

		// Layer 2b: Cross-fading inactive hint label locked dead-center inside the morphing pill.
		if (isMorphVisible && hasAnchor) {
			val startCenterX = (startPillLeft + startPillRight) * 0.5f
			val startCenterY = (startPillTop + startPillBottom) * 0.5f
			val targetCenterX = (targetPillLeft + targetPillRight) * 0.5f
			val targetCenterY = (targetPillTop + targetPillBottom) * 0.5f
			Box(
				modifier = Modifier
					.fillMaxSize()
					.graphicsLayer {
						val p = openProgress.value.coerceIn(0f, 1f)
						alpha = (1f - p / 0.38f).coerceIn(0f, 1f)
					},
			) {
				Row(
					modifier = Modifier
						.layout { measurable, c ->
							val w = (startPillRight - startPillLeft).roundToInt().coerceAtLeast(0)
							val h = (startPillBottom - startPillTop).roundToInt().coerceAtLeast(0)
							val placeable = measurable.measure(Constraints.fixed(w, h))
							val layoutW = if (c.hasBoundedWidth) c.maxWidth else placeable.width
							val layoutH = if (c.hasBoundedHeight) c.maxHeight else placeable.height
							layout(layoutW, layoutH) {
								placeable.place(startPillLeft.roundToInt(), startPillTop.roundToInt())
							}
						}
						.graphicsLayer {
							val p = openProgress.value.coerceIn(0f, 1f)
							translationX = (targetCenterX - startCenterX) * p * 0.4f
							translationY = (targetCenterY - startCenterY) * p
						}
						.padding(horizontal = 20.dp),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
					verticalAlignment = Alignment.CenterVertically,
				) {
					Icon(
						painter = painterResource(R.drawable.ic_search),
						contentDescription = null,
						tint = colors.onSecondaryContainer,
						modifier = Modifier.size(20.dp),
					)
					Text(
						text = query.ifEmpty { hint },
						style = MaterialTheme.typography.bodyLarge.copy(
							fontSize = 16.sp,
							fontWeight = FontWeight.Normal,
						),
						color = colors.onSecondaryContainer,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
				}
			}
		}

		// Layer 2c & 3: Active M3E search bar interior (translating smoothly with the pill) + suggestions.
		Box(
			modifier = Modifier
				.fillMaxSize()
				.windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top)),
			contentAlignment = Alignment.TopCenter,
		) {
			Column(
				modifier = Modifier
					.width(colWidthDp)
					.fillMaxHeight(),
			) {
				M3EMergedSearchBar(
					query = query,
					onQueryChange = onQueryChange,
					onBack = {
						keyboard?.hide()
						onRequestClose()
					},
					onSubmit = { submitted ->
						keyboard?.hide()
						onSubmit(submitted)
					},
					hint = hint,
					focusRequester = focusRequester,
					isIncognito = isIncognito,
					showSubmitButton = true,
					onVoiceSearch = onVoiceSearch,
					containerColor = Color.Transparent,
					modifier = Modifier
						.fillMaxWidth()
						.padding(horizontal = 12.dp, vertical = 8.dp)
						.graphicsLayer {
							val p = openProgress.value.coerceIn(0f, 1f)
							alpha = ((p - 0.28f) / 0.50f).coerceIn(0f, 1f)
							translationY = (startPillTop - targetPillTop) * (1f - p)
						},
				)

				Box(
					modifier = Modifier
						.fillMaxWidth()
						.weight(1f)
						.graphicsLayer {
							val p = openProgress.value.coerceIn(0f, 1f)
							val contentAlpha = ((p - 0.35f) / 0.50f).coerceIn(0f, 1f)
							alpha = contentAlpha
							translationY = contentRisePx * (1f - contentAlpha)
						},
				) {
					SearchSuggestionScreen(
						items = suggestions,
						imageLoader = imageLoader,
						listener = listener,
						onDeleteQuery = onDeleteQuery,
						onClearHistory = onClearHistory,
					)
				}
			}
		}
	}
}
