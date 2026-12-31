package org.koitharu.kotatsu.status

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test
import org.koitharu.kotatsu.parsers.model.MangaState
import java.io.IOException

class MangaBakaClientTest {

	@Test
	fun followsMergedRecordRedirectAndReturnsTheFinalIdAndStatus() = runTest {
		val client = createClient { request ->
			when (request.url.encodedPath) {
				"/book/old" -> """{"data":{"id":"old","status":"merged","merged_with":"new"}}"""
				"/book/new" -> """{"data":{"id":"new","status":"completed"}}"""
				else -> error("Unexpected request ${request.url}")
			}
		}

		val result = client.findById("old")

		assertEquals("new", result?.externalId)
		assertEquals(MangaState.FINISHED, result?.state)
	}

	@Test
	fun mergedRecordCycleFailsClosedAfterBoundedFollow() = runTest {
		val client = createClient { request ->
			val next = if (request.url.encodedPath.endsWith("/a")) "b" else "a"
			"""{"data":{"id":"${next}","status":"merged","merged_with":"${next}"}}"""
		}

		expectIncompleteCandidateSet {
			client.findById("a")
		}
	}

	@Test
	fun overCapSearchFailsClosedBeforeReturningAStatus() = runTest {
		val results = (1..11).joinToString(",") { """{"id":"$it","title":"Book"}""" }
		val client = createClient { request ->
			if (request.url.encodedPath.endsWith("/search")) {
				"""{"data":[$results]}"""
			} else {
				error("Over-cap search must not fetch details")
			}
		}

		expectIncompleteCandidateSet {
			client.findByTitle("Book")
		}
	}

	@Test
	fun detailFetchFailureDoesNotReturnAMatchedStatus() = runTest {
		var detailRequests = 0
		val httpClient = OkHttpClient.Builder()
			.addInterceptor { chain ->
				val request = chain.request()
				if (request.url.encodedPath.endsWith("/search")) {
					mockResponse(request, 200, """{"data":[{"id":"1","title":"Book"}]}""")
				} else {
					detailRequests++
					mockResponse(request, 503, """{"error":"unavailable"}""")
				}
			}
			.build()
		val client = MangaBakaClient(httpClient, noDelayQueue())

		try {
			client.findByTitle("Book")
			fail("Expected repeated detail failures to fail closed")
		} catch (e: StatusHttpException) {
			assertEquals(4, detailRequests)
			assertEquals(503, e.statusCode)
			assertEquals(true, e.retryable)
		}
	}

	@Test
	fun detailFetchFailureDoesNotWriteAStatus() = runTest {
		assertNoWriteWhenResolutionFails(StatusHttpException(503, retryable = true))
	}

	@Test
	fun overCapTruncationDoesNotWriteAStatus() = runTest {
		assertNoWriteWhenResolutionFails(
			IncompleteStatusCandidateSetException("Search response was truncated"),
		)
	}

	private suspend fun assertNoWriteWhenResolutionFails(error: IOException) {
		var writes = 0
		try {
			resolveAndPersistConfirmedStatus(
				resolve = { throw error },
				persist = { writes++ },
			)
			fail("Expected resolution failure")
		} catch (actual: IOException) {
			assertSame(error, actual)
		}
		assertEquals(0, writes)
	}

	private fun createClient(body: (okhttp3.Request) -> String): MangaBakaClient {
		val httpClient = OkHttpClient.Builder()
			.addInterceptor { chain ->
				val request = chain.request()
				mockResponse(request, 200, body(request))
			}
			.build()
		return MangaBakaClient(httpClient, noDelayQueue())
	}

	private fun noDelayQueue() = StatusRequestQueue(
		throttle = StatusRequestThrottle(
			intervalMillis = 0L,
			clockMillis = { 0L },
			sleep = {},
		),
		sleep = {},
		wallClockMillis = { 0L },
	)

	private fun mockResponse(request: okhttp3.Request, code: Int, body: String): Response =
		Response.Builder()
			.request(request)
			.protocol(Protocol.HTTP_1_1)
			.code(code)
			.message("Mock")
			.body(body.toResponseBody("application/json".toMediaType()))
			.build()

	private suspend fun expectIncompleteCandidateSet(block: suspend () -> Unit) {
		try {
			block()
			fail("Expected incomplete candidate set")
		} catch (_: IncompleteStatusCandidateSetException) {
			// Expected fail-closed outcome.
		}
	}
}
