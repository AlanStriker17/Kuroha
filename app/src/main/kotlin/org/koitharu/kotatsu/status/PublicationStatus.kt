package org.koitharu.kotatsu.status

import java.util.Locale

enum class PublicationStatus {
	ONGOING,
	ON_HIATUS,
	COMPLETED,
	CANCELLED;

	companion object {
		fun fromMangaBaka(value: String?): PublicationStatus? = when (value?.trim()?.lowercase(Locale.ROOT)) {
			"releasing" -> ONGOING
			"completed" -> COMPLETED
			"hiatus" -> ON_HIATUS
			"cancelled" -> CANCELLED
			else -> null
		}

		fun fromApi(value: String?): PublicationStatus? {
			val normalized = value?.trim()?.lowercase(Locale.ROOT)
				?.replace('-', '_')?.replace(' ', '_') ?: return null
			return when (normalized) {
				"ongoing", "publishing", "releasing", "current", "active", "in_progress" -> ONGOING
				"completed", "complete", "finished", "end", "publishing_finished" -> COMPLETED
				"hiatus", "paused", "on_hold", "on_hiatus", "onhiatus" -> ON_HIATUS
				"cancelled", "canceled", "abandoned", "discontinued" -> CANCELLED
				else -> null
			}
		}
	}
}