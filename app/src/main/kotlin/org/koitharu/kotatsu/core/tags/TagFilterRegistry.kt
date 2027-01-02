package org.koitharu.kotatsu.core.tags

object TagFilterRegistry {
    @Volatile
    var state: TagFilterState = TagFilterState.Disabled
}
EOF