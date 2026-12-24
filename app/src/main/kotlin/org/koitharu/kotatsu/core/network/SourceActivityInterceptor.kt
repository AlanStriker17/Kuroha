package org.koitharu.kotatsu.core.network

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.Interceptor
import okhttp3.Response
import okio.IOException
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.db.dao.SourceActivityDao
import org.koitharu.kotatsu.core.db.entity.SourceActivityEntity
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.parsers.network.CloudFlareHelper
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.mutex

@Singleton
class SourceActivityInterceptor @Inject constructor(
	private val database: MangaDatabase,
	private val settings: AppSettings,
	@ApplicationContext context: Context,
) : Interceptor {

	private val dao: SourceActivityDao = database.getSourceActivityDao()
	private val buffer = ConcurrentLinkedQueue<SourceActivityEntity>()
	private val flushMutex = mutex()
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

	private val isEnabled: Boolean
		get() = settings.isSourceActivityLogEnabled

	init {
		scope.launch {
			while (scope.isActive) {
				try {
					delay(10_000)
					flush()
				} catch (e: Exception) {
					// Logging must never fail the network thread.
				}
			}
		}
	}

	override fun intercept(chain: Interceptor.Chain): Response {
		if (!isEnabled) {
			return chain.proceed(chain.request())
		}

		val request = chain.request()
		val source = request.tag(MangaSource::class.java)
		if (source == null) {
			return chain.proceed(request)
		}

		val start = System.currentTimeMillis()
		val host = request.url.host

		return try {
			val response = chain.proceed(request)
			val latencyMs = System.currentTimeMillis() - start
			val errorType = classifyError(response)
			record(source.name, host, response.code, latencyMs, errorType)
			response
		} catch (e: IOException) {
			val latencyMs = System.currentTimeMillis() - start
			val errorType = if (e is SocketTimeoutException) "timeout" else "network"
			record(source.name, host, 0, latencyMs, errorType)
			throw e
		}
	}

	private fun classifyError(response: Response): String? {
		if (response.code in 200..299) {
			return null
		}
		try {
			val protection = CloudFlareHelper.checkResponseForProtection(response)
			if (protection == CloudFlareHelper.PROTECTION_BLOCKED ||
				protection == CloudFlareHelper.PROTECTION_CAPTCHA
			) {
				return "cloudflare"
			}
		} catch (e: Exception) {
			// Ignore classification failures; fall through to HTTP code classification.
		}
		return "http_${response.code}"
	}

	private fun record(sourceId: String, host: String, status: Int, latencyMs: Long, errorType: String?) {
		try {
			buffer.add(
				SourceActivityEntity(
					timestamp = System.currentTimeMillis(),
					sourceId = sourceId,
					host = host,
					status = status,
					latencyMs = latencyMs,
					errorType = errorType,
				)
			)
			if (buffer.size >= 20) {
				scope.launch { flush() }
			}
		} catch (e: Exception) {
			// Logging must never fail a request.
		}
	}

	private suspend fun flush() {
		flushMutex.withLock {
			val batch = mutableListOf<SourceActivityEntity>()
			while (buffer.size > 0 && batch.size < 500) {
				buffer.poll()?.let { batch.add(it) }
			}
			if (batch.isEmpty()) {
				return
			}
			try {
				dao.insertAll(batch)
				dao.deleteOldestKeeping500()
			} catch (e: Exception) {
				// Database errors must never fail a network request.
			}
		}
	}
}
