package org.koitharu.kotatsu.status

import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.koitharu.kotatsu.parsers.util.await
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min

@Singleton
class StatusRequestQueue internal constructor(
	private val throttle: StatusRequestThrottle,
	private val sleep: suspend (Long) -> Unit,
	private val wallClockMillis: () -> Long,
) {

	@Inject
	constructor() : this(
		throttle = StatusRequestThrottle(
			intervalMillis = MIN_REQUEST_INTERVAL_MILLIS,
			clockMillis = SystemClock::elapsedRealtime,
			sleep = { delay(it) },
		),
		sleep = { delay(it) },
		wallClockMillis = System::currentTimeMillis,
	)

	suspend fun execute(client: OkHttpClient, request: Request): Response {
		var attempt = 0
		while (true) {
			throttle.awaitSlot()
			val response = client.newCall(request).await()
			val code = response.code
			if (code == HTTP_TOO_MANY_REQUESTS || code in HTTP_SERVER_ERROR..599) {
				val retryAfter = response.retryAfterMillis()
				response.close()
				if (attempt >= MAX_RETRIES) {
					throw StatusHttpException(code, retryable = true)
				}
				val backoff = min(INITIAL_BACKOFF_MILLIS * (1L shl attempt), MAX_BACKOFF_MILLIS)
				sleep(retryAfter ?: backoff)
				attempt++
				continue
			}
			if (!response.isSuccessful) {
				response.close()
				throw StatusHttpException(code, retryable = false)
			}
			return response
		}
	}

	private fun Response.retryAfterMillis(): Long? {
		val value = header("Retry-After") ?: return null
		value.toLongOrNull()?.let { seconds ->
			return seconds.coerceIn(0L, Long.MAX_VALUE / 1_000L) * 1_000L
		}
		val retryAt = try {
			ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
		} catch (_: DateTimeParseException) {
			return null
		}
		return (retryAt - wallClockMillis()).coerceAtLeast(0L)
	}

	private companion object {

		const val HTTP_TOO_MANY_REQUESTS = 429
		const val HTTP_SERVER_ERROR = 500
		const val MIN_REQUEST_INTERVAL_MILLIS = 750L
		const val INITIAL_BACKOFF_MILLIS = 1_000L
		const val MAX_BACKOFF_MILLIS = 60_000L
		const val MAX_RETRIES = 3
	}
}

internal class StatusRequestThrottle(
	private val intervalMillis: Long,
	private val clockMillis: () -> Long,
	private val sleep: suspend (Long) -> Unit,
) {

	private val mutex = Mutex()
	private var hasPreviousRequest = false
	private var lastRequestAt = 0L

	suspend fun awaitSlot() = mutex.withLock {
		if (hasPreviousRequest) {
			val elapsed = (clockMillis() - lastRequestAt).coerceAtLeast(0L)
			sleep((intervalMillis - elapsed).coerceAtLeast(0L))
		}
		lastRequestAt = clockMillis()
		hasPreviousRequest = true
	}
}

class StatusHttpException(
	val statusCode: Int,
	val retryable: Boolean,
) : IOException("Status metadata server returned HTTP $statusCode")
