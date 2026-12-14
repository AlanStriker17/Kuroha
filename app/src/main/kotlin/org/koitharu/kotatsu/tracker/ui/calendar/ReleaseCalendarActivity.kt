package org.koitharu.kotatsu.tracker.ui.calendar

import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import androidx.viewbinding.ViewBinding
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.ui.BaseActivity
import org.koitharu.kotatsu.core.util.ext.mangaSourceExtra
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import org.koitharu.kotatsu.settings.compose.groupItemShape
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs

class ReleaseCalendarBinding(
	val composeView: ComposeView,
) : ViewBinding {
	override fun getRoot(): View = composeView
}

@AndroidEntryPoint
class ReleaseCalendarActivity : BaseActivity<ReleaseCalendarBinding>() {

	@Inject
	lateinit var coil: ImageLoader

	private val viewModel by viewModels<ReleaseCalendarViewModel>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val composeView = ComposeView(this).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			setContent {
				KurohaTheme {
					val state by viewModel.uiState.collectAsState()
					ReleaseCalendarScreen(
						state = state,
						imageLoader = coil,
						onBack = { finish() },
						onRefresh = viewModel::refresh,
						onMangaClick = { item ->
							startActivity(AppRouter.detailsIntent(this@ReleaseCalendarActivity, item.entry.manga))
						},
					)
				}
			}
		}
		setContentView(ReleaseCalendarBinding(composeView))
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat = insets
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReleaseCalendarScreen(
	state: ReleaseCalendarUiState,
	imageLoader: ImageLoader,
	onBack: () -> Unit,
	onRefresh: () -> Unit,
	onMangaClick: (ReleaseCalendarItem) -> Unit,
) {
	val cs = MaterialTheme.colorScheme
	val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
	val pullToRefreshState = rememberPullToRefreshState()
	var selectedBucket by remember { mutableStateOf<ReleaseBucket?>(null) }

	val nonEmptyBuckets = remember(state.sections) {
		ReleaseBucket.entries.filter { state.sections[it].orEmpty().isNotEmpty() }
	}
	val activeBucket = selectedBucket?.takeIf { it in nonEmptyBuckets }
	val totalCount = remember(state.sections) {
		state.sections.values.sumOf { it.size }
	}

	Scaffold(
		modifier = Modifier
			.fillMaxSize()
			.nestedScroll(scrollBehavior.nestedScrollConnection),
		containerColor = cs.surface,
		topBar = {
			LargeTopAppBar(
				title = {
					Text(
						text = stringResource(R.string.release_calendar),
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
				},
				navigationIcon = {
					IconButton(onClick = onBack) {
						Icon(
							painter = painterResource(R.drawable.ic_arrow_back),
							contentDescription = null,
						)
					}
				},
				actions = {
					IconButton(onClick = onRefresh) {
						Icon(
							painter = painterResource(R.drawable.ic_sync),
							contentDescription = stringResource(R.string.update),
						)
					}
				},
				colors = TopAppBarDefaults.topAppBarColors(
					containerColor = cs.surface,
					scrolledContainerColor = cs.surfaceContainer,
				),
				scrollBehavior = scrollBehavior,
			)
		},
	) { padding ->
		when {
			state.isLoading && state.sections.isEmpty() -> {
				Box(
					modifier = Modifier
						.fillMaxSize()
						.padding(padding),
					contentAlignment = Alignment.Center,
				) {
					LoadingIndicator()
				}
			}

			state.sections.isEmpty() -> {
				Box(
					modifier = Modifier
						.fillMaxSize()
						.padding(padding)
						.padding(horizontal = 32.dp),
					contentAlignment = Alignment.Center,
				) {
					Column(
						horizontalAlignment = Alignment.CenterHorizontally,
						verticalArrangement = Arrangement.spacedBy(14.dp),
					) {
						Surface(
							shape = CircleShape,
							color = cs.surfaceContainerHigh,
							modifier = Modifier.size(72.dp),
						) {
							Box(contentAlignment = Alignment.Center) {
								Icon(
									painter = painterResource(R.drawable.ic_sort_by_date),
									contentDescription = null,
									tint = cs.primary,
									modifier = Modifier.size(32.dp),
								)
							}
						}
						Text(
							text = stringResource(R.string.release_calendar_empty),
							style = MaterialTheme.typography.bodyLarge,
							color = cs.onSurfaceVariant,
							textAlign = TextAlign.Center,
						)
						FilledTonalButton(onClick = onRefresh) {
							Icon(
								painter = painterResource(R.drawable.ic_sync),
								contentDescription = null,
								modifier = Modifier.size(18.dp),
							)
							Spacer(Modifier.width(8.dp))
							Text(text = stringResource(R.string.update))
						}
					}
				}
			}

			else -> {
				PullToRefreshBox(
					isRefreshing = state.isLoading,
					onRefresh = onRefresh,
					state = pullToRefreshState,
					indicator = {
						PullToRefreshDefaults.LoadingIndicator(
							state = pullToRefreshState,
							isRefreshing = state.isLoading,
							modifier = Modifier.align(Alignment.TopCenter),
						)
					},
					modifier = Modifier
						.fillMaxSize()
						.padding(padding),
				) {
					val visibleBuckets = if (activeBucket != null) {
						listOf(activeBucket)
					} else {
						nonEmptyBuckets
					}
					val maxChipRowWidth = LocalConfiguration.current.screenWidthDp.dp

					LazyColumn(
						modifier = Modifier
							.fillMaxSize()
							.navigationBarsPadding(),
						contentPadding = PaddingValues(bottom = 24.dp),
					) {
						if (nonEmptyBuckets.size > 1) {
							item(key = "bucket_filter_row") {
								LazyRow(
									contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
									horizontalArrangement = Arrangement.spacedBy(8.dp),
									modifier = Modifier
										.widthIn(max = maxChipRowWidth)
										.fillMaxWidth(),
								) {
									item(key = "bucket_all") {
										FilterChip(
											selected = activeBucket == null,
											onClick = { selectedBucket = null },
											label = {
												Text("${stringResource(R.string.all_favourites)} ($totalCount)", maxLines = 1)
											},
											shape = CircleShape,
											colors = FilterChipDefaults.filterChipColors(
												containerColor = cs.surfaceContainer,
												selectedContainerColor = cs.secondaryContainer,
												selectedLabelColor = cs.onSecondaryContainer,
											),
											border = null,
										)
									}
									items(nonEmptyBuckets, key = { "chip_${it.name}" }) { bucket ->
										val count = state.sections[bucket]?.size ?: 0
										val isErrorBucket = bucket == ReleaseBucket.OVERDUE
										FilterChip(
											selected = activeBucket == bucket,
											onClick = {
												selectedBucket = if (activeBucket == bucket) null else bucket
											},
											label = {
												Text("${bucketTitle(bucket)} ($count)", maxLines = 1)
											},
											shape = CircleShape,
											colors = FilterChipDefaults.filterChipColors(
												containerColor = cs.surfaceContainer,
												selectedContainerColor = if (isErrorBucket) {
													cs.errorContainer
												} else {
													cs.secondaryContainer
												},
												selectedLabelColor = if (isErrorBucket) {
													cs.onErrorContainer
												} else {
													cs.onSecondaryContainer
												},
											),
											border = null,
										)
									}
								}
							}
						}

						visibleBuckets.forEach { bucket ->
							val items = state.sections[bucket].orEmpty()
							if (items.isNotEmpty()) {
								item(key = "header_${bucket.name}") {
									Row(
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(8.dp),
										modifier = Modifier
											.fillMaxWidth()
											.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
									) {
										Text(
											text = bucketTitle(bucket),
											style = MaterialTheme.typography.titleSmall,
											fontWeight = FontWeight.SemiBold,
											color = if (bucket == ReleaseBucket.OVERDUE) {
												cs.error
											} else {
												cs.primary
											},
										)
										Surface(
											shape = CircleShape,
											color = if (bucket == ReleaseBucket.OVERDUE) {
												cs.errorContainer
											} else {
												cs.primaryContainer
											},
										) {
											Text(
												text = items.size.toString(),
												style = MaterialTheme.typography.labelSmall,
												fontWeight = FontWeight.SemiBold,
												color = if (bucket == ReleaseBucket.OVERDUE) {
													cs.onErrorContainer
												} else {
													cs.onPrimaryContainer
												},
												modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
											)
										}
									}
								}
								itemsIndexed(
									items = items,
									key = { _, item -> item.entry.manga.id },
								) { index, item ->
									Box(
										modifier = Modifier.padding(
											start = 16.dp,
											end = 16.dp,
											bottom = if (index < items.lastIndex) 2.dp else 4.dp,
										),
									) {
										ReleaseCalendarRow(
											item = item,
											shape = groupItemShape(index, items.size),
											imageLoader = imageLoader,
											onClick = { onMangaClick(item) },
										)
									}
								}
							}
						}
					}
				}
			}
		}
	}
}

@Composable
private fun ReleaseCalendarRow(
	item: ReleaseCalendarItem,
	shape: Shape,
	imageLoader: ImageLoader,
	onClick: () -> Unit,
) {
	val cs = MaterialTheme.colorScheme
	val context = LocalContext.current
	val manga = item.entry.manga
	val imageRequest = remember(manga.coverUrl, manga.source) {
		ImageRequest.Builder(context)
			.data(manga.coverUrl)
			.mangaSourceExtra(manga.source)
			.build()
	}
	val formattedDate = remember(item.entry.nextExpectedDate) {
		val date = Instant.ofEpochMilli(item.entry.nextExpectedDate)
			.atZone(ZoneId.systemDefault())
			.toLocalDate()
		DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()).format(date)
	}

	Surface(
		onClick = onClick,
		shape = shape,
		color = cs.surfaceContainer,
		modifier = Modifier.fillMaxWidth(),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			AsyncImage(
				model = imageRequest,
				imageLoader = imageLoader,
				contentDescription = manga.title,
				contentScale = ContentScale.Crop,
				modifier = Modifier
					.size(width = 52.dp, height = 74.dp)
					.clip(RoundedCornerShape(12.dp))
					.background(cs.surfaceContainerHigh),
			)
			Spacer(modifier = Modifier.width(14.dp))
			Column(modifier = Modifier.weight(1f)) {
				Text(
					text = manga.title,
					style = MaterialTheme.typography.titleSmall,
					fontWeight = FontWeight.SemiBold,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
				)
				Spacer(modifier = Modifier.height(4.dp))
				Text(
					text = "${expectedLabel(item.dayDelta)} • $formattedDate",
					style = MaterialTheme.typography.bodySmall,
					color = if (item.dayDelta < 0L) {
						cs.error
					} else {
						cs.primary
					},
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
				Spacer(modifier = Modifier.height(6.dp))
				Surface(
					shape = CircleShape,
					color = cs.secondaryContainer,
				) {
					Text(
						text = stringResource(R.string.release_cadence_days, item.entry.medianGapDays.toInt()),
						style = MaterialTheme.typography.labelSmall,
						color = cs.onSecondaryContainer,
						modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
					)
				}
			}
		}
	}
}

@Composable
private fun bucketTitle(bucket: ReleaseBucket): String = when (bucket) {
	ReleaseBucket.OVERDUE -> stringResource(R.string.release_overdue)
	ReleaseBucket.TODAY -> stringResource(R.string.release_today)
	ReleaseBucket.TOMORROW -> stringResource(R.string.release_tomorrow)
	ReleaseBucket.THIS_WEEK -> stringResource(R.string.release_this_week)
	ReleaseBucket.LATER -> stringResource(R.string.release_later)
}

@Composable
private fun expectedLabel(deltaDays: Long): String = when {
	deltaDays < 0L -> stringResource(R.string.release_overdue_days, abs(deltaDays).toInt())
	deltaDays == 0L -> stringResource(R.string.release_expected_today)
	deltaDays == 1L -> stringResource(R.string.release_expected_tomorrow)
	else -> stringResource(R.string.release_expected_in_days, deltaDays.toInt())
}
