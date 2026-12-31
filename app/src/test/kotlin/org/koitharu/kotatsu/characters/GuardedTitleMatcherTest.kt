package org.koitharu.kotatsu.characters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koitharu.kotatsu.characters.resolve.GuardedTitleMatcher

class GuardedTitleMatcherTest {
    @Test
    fun `threshold boundary rejects 0_84 and accepts 0_85`() {
        val a = "abcdefghijklmnopqrst"
        val b = "abc" + "xxx" + a.substring(6)
        val c = "abc" + "xxxx" + a.substring(7)
        assertEquals(0.85, GuardedTitleMatcher.score(a, b), 1e-9)
        assertEquals(0.80, GuardedTitleMatcher.score(a, c), 1e-9)
        assertFalse(GuardedTitleMatcher.accept(a, c, null, null))
        assertTrue(GuardedTitleMatcher.accept(a, b, null, null))
    }

    @Test
    fun `year mismatch rejects`() {
        assertFalse(GuardedTitleMatcher.accept("Same Title", "same title", 2001, 2002))
    }

    @Test
    fun `exact title passes without year`() {
        assertTrue(GuardedTitleMatcher.accept("Same Title", "same title", null, null))
    }
}
