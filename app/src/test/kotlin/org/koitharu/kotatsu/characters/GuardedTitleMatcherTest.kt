package org.koitharu.kotatsu.characters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koitharu.kotatsu.characters.resolve.GuardedTitleMatcher

class GuardedTitleMatcherTest {
    @Test
    fun `threshold boundary rejects 0_84 and accepts 0_85`() {
        val a = "aaaaaaaaaaaaaaaaaaaa"
        val b = "aaaabaaaaacaaaaadaaa"
        assertEquals(0.85, GuardedTitleMatcher.score(a, b), 1e-9)
        val c = "aaaaabaaaaacaaaaadaaa"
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
