package org.koitharu.kotatsu.novel

import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.novel.addon.NovelAddonManager
import org.koitharu.kotatsu.parsers.model.ContentRating
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.model.MangaListFilter
import org.koitharu.kotatsu.parsers.model.MangaListFilterCapabilities
import org.koitharu.kotatsu.parsers.model.MangaListFilterOptions
import org.koitharu.kotatsu.parsers.model.MangaPage
import org.koitharu.kotatsu.parsers.model.MangaState
import org.koitharu.kotatsu.parsers.model.MangaTag
import org.koitharu.kotatsu.parsers.model.RATING_UNKNOWN
import org.koitharu.kotatsu.parsers.model.SortOrder
import java.util.EnumSet
import java.util.Locale

class NovelMangaRepository(
	override val source: NovelMangaSource,
	private val addonManager: NovelAddonManager,
) : MangaRepository {

	override val sortOrders: Set<SortOrder> = EnumSet.of(SortOrder.POPULARITY)
	override var defaultSortOrder: SortOrder = SortOrder.POPULARITY

	override val filterCapabilities: MangaListFilterCapabilities = MangaListFilterCapabilities(
		isSearchSupported = true,
	)

	override suspend fun getList(offset: Int, order: SortOrder?, filter: MangaListFilter?): List<Manga> {
		if (source == NovelMangaSource.LOCAL_EPUB) return emptyList()
		val engine = addonManager.getEngineOrNull() ?: return emptyList()
		val page = (offset / 20) + 1
		val query = filter?.query?.trim().orEmpty()
		val items = if (query.isNotEmpty()) {
			engine.search(source.pluginId, query, page)
		} else {
			engine.getPopular(source.pluginId, page)
		}
		return items.map { item ->
			val fullUrl = resolveUrl(item.path)
			Manga(
				id = stableId(source.name, item.path),
				title = item.name,
				altTitles = emptySet(),
				url = item.path,
				publicUrl = fullUrl,
				rating = RATING_UNKNOWN,
				contentRating = ContentRating.SAFE,
				coverUrl = resolveUrl(item.cover).ifBlank { null },
				tags = emptySet(),
				state = null,
				authors = emptySet(),
				source = source,
			)
		}
	}

	override suspend fun getDetails(manga: Manga): Manga {
		val engine = addonManager.getEngineOrNull()
			?: throw IllegalStateException("Novel Reader add-on is not installed or enabled")
		if (source == NovelMangaSource.LOCAL_EPUB) {
			val file = java.io.File(manga.url)
			val book = engine.parseEpub(file)
			val chapters = book.chapters.mapIndexed { idx, ch ->
				MangaChapter(
					id = stableId("local_epub:${file.absolutePath}", "$idx:${ch.href}"),
					title = ch.title,
					number = (idx + 1).toFloat(),
					volume = 0,
					url = ch.href,
					scanlator = null,
					uploadDate = 0L,
					branch = null,
					source = NovelMangaSource.LOCAL_EPUB,
				)
			}
			return manga.copy(
				title = book.title.ifBlank { manga.title },
				description = book.description ?: manga.description,
				authors = book.author?.takeIf { it.isNotBlank() }?.let(::setOf) ?: manga.authors,
				chapters = chapters,
			)
		}
		val details = engine.getDetails(source.pluginId, manga.url)
		val chapters = details.chapters.mapIndexed { idx, ch ->
			MangaChapter(
				id = stableId("${source.name}:${manga.url}", ch.path),
				title = ch.name,
				number = ch.chapterNumber ?: (idx + 1).toFloat(),
				volume = 0,
				url = ch.path,
				scanlator = null,
				uploadDate = 0L,
				branch = null,
				source = source,
			)
		}
		val state = when (details.status?.lowercase(Locale.ROOT)) {
			"ongoing" -> MangaState.ONGOING
			"completed", "finished" -> MangaState.FINISHED
			"hiatus", "on hiatus" -> MangaState.PAUSED
			"cancelled", "abandoned" -> MangaState.ABANDONED
			else -> null
		}
		val tags = details.genres.mapNotNull { g ->
			val t = g.trim()
			if (t.isEmpty()) null else MangaTag(title = t, key = t.lowercase(Locale.ROOT), source = source)
		}.toSet()
		return manga.copy(
			title = details.name.ifBlank { manga.title },
			coverUrl = resolveUrl(details.cover).ifBlank { manga.coverUrl },
			authors = details.author?.takeIf { it.isNotBlank() }?.let { setOf(it) } ?: manga.authors,
			state = state ?: manga.state,
			description = details.summary?.takeIf { it.isNotBlank() } ?: manga.description,
			tags = tags.ifEmpty { manga.tags },
			chapters = chapters,
		)
	}

	override suspend fun getPages(chapter: MangaChapter): List<MangaPage> = listOf(
		MangaPage(
			id = chapter.id,
			url = chapter.url,
			preview = null,
			source = source,
		),
	)

	override suspend fun getPageUrl(page: MangaPage): String = resolveUrl(page.url)

	override suspend fun getChapterHtml(chapter: MangaChapter): String? {
		val engine = addonManager.getEngineOrNull() ?: return null
		return engine.getChapterHtml(source.pluginId, chapter.url)
	}

	override suspend fun getFilterOptions(): MangaListFilterOptions = MangaListFilterOptions()

	override suspend fun getRelated(seed: Manga): List<Manga> = emptyList()

	private fun resolveUrl(path: String): String {
		if (path.isBlank()) return ""
		if (path.startsWith("http://") || path.startsWith("https://")) return path
		val base = source.siteUrl.trimEnd('/')
		return if (path.startsWith("/")) "$base$path" else "$base/$path"
	}

	private fun stableId(namespace: String, path: String): Long {
		var h = 1125899906842597L
		for (c in namespace) h = 31 * h + c.code
		h = 31 * h + ':'.code
		for (c in path) h = 31 * h + c.code
		return h
	}
}
