package org.koitharu.kotatsu.novel

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.history.data.HistoryRepository
import org.koitharu.kotatsu.novel.addon.NovelAddonManager
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocalEpubImporter @Inject constructor(
	@ApplicationContext private val context: Context,
	private val addonManager: NovelAddonManager,
	private val historyRepository: HistoryRepository,
	private val favouritesRepository: FavouritesRepository,
) {

	suspend fun importEpub(uri: Uri): Result<Manga> = withContext(Dispatchers.IO) {
		runCatching {
			val engine = addonManager.getEngineOrNull()
				?: throw IllegalStateException("Novel Reader add-on is not enabled")

			val epubsDir = File(context.filesDir, "novel_addon_data/epubs").apply { mkdirs() }
			val hash = uri.toString().hashCode().toUInt().toString(16)
			val destFile = File(epubsDir, "book_$hash.epub")
			context.contentResolver.openInputStream(uri)?.use { input ->
				destFile.outputStream().use { output -> input.copyTo(output) }
			} ?: throw IllegalStateException("Unable to read selected EPUB file")

			val book = engine.parseEpub(destFile)
			if (book.isDrmProtected) {
				destFile.delete()
				throw IllegalStateException("This EPUB is DRM-protected and cannot be imported.")
			}

			val coverUrl = book.coverBytes?.let { bytes ->
				val coversDir = File(context.filesDir, "novel_addon_data/covers").apply { mkdirs() }
				val coverFile = File(coversDir, "cover_$hash.jpg")
				coverFile.writeBytes(bytes)
				coverFile.toURI().toString()
			}.orEmpty()

			val mangaId = ("local_epub:${destFile.absolutePath}").hashCode().toLong() and 0x7FFFFFFFL or (1L shl 42)
			val chapters = book.chapters.mapIndexed { idx, ch ->
				MangaChapter(
					id = ("local_epub_ch:${destFile.absolutePath}:$idx:${ch.href}").hashCode().toLong() and 0x7FFFFFFFL or (1L shl 43),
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

			val manga = Manga(
				id = mangaId,
				title = book.title,
				altTitles = emptySet(),
				url = destFile.absolutePath,
				publicUrl = destFile.toURI().toString(),
				rating = -1f,
				contentRating = null,
				coverUrl = coverUrl.ifBlank { null },
				tags = emptySet(),
				state = null,
				authors = book.author?.takeIf { it.isNotBlank() }?.let(::setOf).orEmpty(),
				description = book.description,
				chapters = chapters,
				source = NovelMangaSource.LOCAL_EPUB,
			)

			val firstChapterId = chapters.firstOrNull()?.id ?: 0L
			runCatching {
				historyRepository.addOrUpdate(
					manga = manga,
					chapterId = firstChapterId,
					page = 0,
					scroll = 0,
					percent = 0f,
					force = true,
				)
			}
			runCatching {
				val categories = favouritesRepository.observeCategories().first()
				val targetCategoryId = categories.firstOrNull()?.id
				if (targetCategoryId != null) {
					favouritesRepository.addToCategory(targetCategoryId, listOf(manga))
				}
			}
			manga
		}
	}
}
