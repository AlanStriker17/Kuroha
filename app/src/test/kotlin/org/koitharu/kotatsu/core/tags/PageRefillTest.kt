package org.koitharu.kotatsu.core.tags

import org.junit.Assert.assertEquals
import org.junit.Test

class PageRefillTest {
    @Test fun refillsWhenPageFullyBlocked() {
        val pages = listOf(
            listOf(1, 2), // all blocked
            listOf(3),     // passes
        )
        val result = PageRefill.refill(
            fetch = { p -> pages.getOrElse(p) { emptyList() } },
            filter = { it == 3 },
        )
        assertEquals(listOf(3), result)
    }

    @Test fun genuineEmptyEndReturnsEmpty() {
        val result = PageRefill.refill(
            fetch = { emptyList() },
            filter = { true },
        )
        assertEquals(emptyList<Int>(), result)
    }

    @Test fun capPreventsInfiniteLoop() {
        val result = PageRefill.refill(
            fetch = { listOf(1) }, // always blocked
            filter = { false },
            maxAttempts = 3,
        )
        assertEquals(emptyList<Int>(), result)
    }
}
EOF