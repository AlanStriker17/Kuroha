package org.koitharu.kotatsu.status

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class StatusRequestQueueTest {

	@Test
	fun honorsRetryAfterForTooManyRequests() = runTest {
		val waits = ArrayList<Long>()
		var requests = 0
		val client = OkHttpClient.Builder()
			.addInterceptor { chain ->
				requests++
				if (requests == 1) {
					response(chain.request(), 429, """{}""").newBuilder()
						.header("Retry-After", "5")
						.build()
				} else {
					response(chain.request(), 200, """{}""")
				}
			}
			.build()

		queue(waits).execute(client, request()).close()

		assertEquals(2, requests)
		assertEquals(listOf(5_000L), waits)
	}

	@Test
	fun appliesExponentialBackoffToServerErrors() = runTest {
		val waits = ArrayList<Long>()
		var requests = 0
		val client = OkHttpClient.Builder()
			.addInterceptor { chain ->
				requests++
				response(chain.request(), if (requests < 4) 503 else 200, """{}""")
			}
			.build()

		queue(waits).execute(client, request()).close()

		assertEquals(4, requests)
		assertEquals(listOf(1_000L, 2_000L, 4_000L), waits)
	}

	private fun queue(waits: MutableList<Long>) = StatusRequestQueue(
		throttle = StatusRequestThrottle(0L, { 0L }, {}),
		sleep = { waits += it },
		wallClockMillis = { 0L },
	)

	private fun request() = Request.Builder().url("https://status.test/").build()

	private fun response(request: Request, code: Int, body: String) = Response.Builder()
		.request(request)
		.protocol(Protocol.HTTP_1_1)
		.code(code)
		.message("Mock")
		.body(body.toResponseBody())
		.build()
}
