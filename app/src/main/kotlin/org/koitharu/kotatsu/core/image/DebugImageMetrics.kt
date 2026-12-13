package org.koitharu.kotatsu.core.image

import android.util.Log
import coil3.EventListener
import coil3.decode.DataSource
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import java.util.concurrent.atomic.AtomicLong

// TEMPORARY PIN-056 instrumentation. The listener is installed only in
// BuildConfig.DEBUG builds (see AppModule.provideCoil). Remove after measurement.
object DebugImageMetrics {

	private const val TAG = "PIN056"
	private const val SNAPSHOT_EVERY = 100L

	val requests = AtomicLong(0)
	val memoryCacheHits = AtomicLong(0)
	val diskCacheHits = AtomicLong(0)
	val networkLoads = AtomicLong(0)
	val errors = AtomicLong(0)
	val cancels = AtomicLong(0)

	fun onRequestStarted() {
		val count = requests.incrementAndGet()
		if (count % SNAPSHOT_EVERY == 0L) {
			logSnapshot()
		}
	}

	fun onImageSuccess(dataSource: DataSource) {
		when (dataSource) {
			DataSource.MEMORY, DataSource.MEMORY_CACHE -> memoryCacheHits.incrementAndGet()
			DataSource.DISK -> diskCacheHits.incrementAndGet()
			DataSource.NETWORK -> networkLoads.incrementAndGet()
			else -> Unit
		}
	}

	fun onImageError() {
		errors.incrementAndGet()
	}

	fun onImageCancelled() {
		cancels.incrementAndGet()
	}

	fun logSnapshot() {
		Log.d(
			TAG,
			"images requests=${requests.get()} memory=${memoryCacheHits.get()} " +
				"disk=${diskCacheHits.get()} network=${networkLoads.get()} " +
				"errors=${errors.get()} cancels=${cancels.get()}",
		)
	}
}

class DebugImageMetricsListener : EventListener() {

	override fun onStart(request: ImageRequest) {
		super.onStart(request)
		DebugImageMetrics.onRequestStarted()
	}

	override fun onSuccess(request: ImageRequest, result: SuccessResult) {
		super.onSuccess(request, result)
		DebugImageMetrics.onImageSuccess(result.dataSource)
	}

	override fun onError(request: ImageRequest, result: ErrorResult) {
		super.onError(request, result)
		DebugImageMetrics.onImageError()
	}

	override fun onCancel(request: ImageRequest) {
		super.onCancel(request)
		DebugImageMetrics.onImageCancelled()
	}
}

class DebugCompositeEventListener(
	private val primary: EventListener,
	private val secondary: EventListener,
) : EventListener() {

	override fun onStart(request: ImageRequest) {
		primary.onStart(request)
		secondary.onStart(request)
	}

	override fun onSuccess(request: ImageRequest, result: SuccessResult) {
		primary.onSuccess(request, result)
		secondary.onSuccess(request, result)
	}

	override fun onError(request: ImageRequest, result: ErrorResult) {
		primary.onError(request, result)
		secondary.onError(request, result)
	}

	override fun onCancel(request: ImageRequest) {
		primary.onCancel(request)
		secondary.onCancel(request)
	}
}
