package org.koitharu.kotatsu.core.tags

import org.junit.Assert.assertEquals
import org.junit.Test

class BlockedTagsParserTest {
    @Test fun parseSplitsTrimDedupesAndNormalizes() {
        assertEquals(
            setOf("yaoi", "raw", "netorare"),
            parseBlockedTags("yaoi, raw , , netorare"),
        )
    }

    @Test fun emptyInputYieldsEmptySet() {
        assertEquals(emptySet<String>(), parseBlockedTags(""))
        assertEquals(emptySet<String>(), parseBlockedTags("   "))
    }

    @Test fun caseAndSpaceVariantsDedupe() {
        assertEquals(setOf("raw"), parseBlockedTags("RAW, raw ,  RAW "))
    }
}