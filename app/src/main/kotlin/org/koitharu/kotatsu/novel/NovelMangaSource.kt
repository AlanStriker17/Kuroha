package org.koitharu.kotatsu.novel

import org.koitharu.kotatsu.parsers.model.MangaSource

data class NovelMangaSource(
	val pluginId: String,
	val displayName: String,
	val lang: String,
	val iconUrl: String,
	val siteUrl: String,
) : MangaSource {
	override val name: String = "$PREFIX$pluginId"

	companion object {
		const val PREFIX = "NOVEL_"
	}
}
