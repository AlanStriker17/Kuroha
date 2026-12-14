package org.koitharu.kotatsu.novel.addon

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import dalvik.system.PathClassLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.koitharu.kotatsu.core.network.MangaHttpClient
import org.koitharu.kotatsu.novel.NovelMangaSource
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

sealed interface NovelAddonStatus {
	data object NotInstalled : NovelAddonStatus
	data class Downloading(val progress: Float) : NovelAddonStatus
	data class Installed(
		val version: String,
		val enabled: Boolean,
		val loaded: Boolean,
		val updateAvailable: String? = null,
	) : NovelAddonStatus

	data class Error(val message: String) : NovelAddonStatus
}

@Singleton
class NovelAddonManager @Inject constructor(
	@ApplicationContext private val context: Context,
	@MangaHttpClient private val httpClient: OkHttpClient,
) {
	private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
	private val addonsDir = File(context.filesDir, "addons")
	private val addonApkFile = File(addonsDir, NovelAddonConstants.ASSET_APK_NAME)
	private val addonDataDir = File(context.filesDir, "novel_addon_data")

	private val _status = MutableStateFlow<NovelAddonStatus>(NovelAddonStatus.NotInstalled)
	val status: StateFlow<NovelAddonStatus> = _status.asStateFlow()

	private val _installedSources = MutableStateFlow<List<NovelMangaSource>>(emptyList())
	val installedSources: StateFlow<List<NovelMangaSource>> = _installedSources.asStateFlow()

	@Volatile
	private var activeEngine: NovelAddonEngine? = null

	@Volatile
	private var activeClassLoader: PathClassLoader? = null

	init {
		instance = this
		refreshState()
	}

	val isEnabled: Boolean
		get() = prefs.getBoolean(KEY_ENABLED, false) && addonApkFile.exists()

	fun getEngineOrNull(): NovelAddonEngine? {
		if (!isEnabled) return null
		activeEngine?.let { return it }
		return synchronized(this) {
			activeEngine ?: loadEngineLocked()
		}
	}

	fun refreshState() {
		if (!addonApkFile.exists()) {
			unloadLocked()
			_status.value = NovelAddonStatus.NotInstalled
			_installedSources.value = emptyList()
			return
		}
		val enabled = prefs.getBoolean(KEY_ENABLED, true)
		val version = prefs.getString(KEY_VERSION, "1.0.0") ?: "1.0.0"
		val engine = if (enabled) getEngineOrNull() else null
		_status.value = NovelAddonStatus.Installed(
			version = version,
			enabled = enabled,
			loaded = engine != null,
		)
		refreshInstalledSources()
	}

	fun refreshInstalledSources() {
		val engine = getEngineOrNull()
		_installedSources.value = engine?.getInstalledPlugins()?.map {
			NovelMangaSource(
				pluginId = it.id,
				displayName = it.name,
				lang = it.lang,
				iconUrl = it.iconUrl,
				siteUrl = it.site,
			)
		}.orEmpty()
	}

	fun setEnabled(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_ENABLED, enabled) }
		if (!enabled) {
			synchronized(this) { unloadLocked() }
		} else {
			synchronized(this) { loadEngineLocked() }
		}
		refreshState()
	}

	suspend fun checkForUpdate(): String? = withContext(Dispatchers.IO) {
		runCatching {
			val release = fetchLatestRelease()
			val current = prefs.getString(KEY_VERSION, null)
			if (current != null && release.tagName != current) {
				val curStatus = _status.value
				if (curStatus is NovelAddonStatus.Installed) {
					_status.value = curStatus.copy(updateAvailable = release.tagName)
				}
				release.tagName
			} else {
				null
			}
		}.getOrNull()
	}

	suspend fun downloadAndInstall(): Result<String> = withContext(Dispatchers.IO) {
		runCatching {
			_status.value = NovelAddonStatus.Downloading(0.05f)
			val release = fetchLatestRelease()
			val apkUrl = release.apkUrl ?: throw IOException("Release ${release.tagName} has no addon APK")

			addonsDir.mkdirs()
			addonDataDir.mkdirs()
			val tempFile = File(addonsDir, "${NovelAddonConstants.ASSET_APK_NAME}.tmp")
			if (tempFile.exists()) tempFile.delete()

			downloadFile(apkUrl, tempFile) { frac ->
				_status.value = NovelAddonStatus.Downloading(0.1f + frac * 0.75f)
			}

			val expectedSha256 = release.checksumsUrl?.let { fetchExpectedSha256(it) }
			if (expectedSha256 != null) {
				val actualSha256 = sha256Hex(tempFile)
				if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
					tempFile.delete()
					throw SecurityException("SHA-256 verification failed for novel addon")
				}
			}

			_status.value = NovelAddonStatus.Downloading(0.92f)
			synchronized(this@NovelAddonManager) {
				unloadLocked()
				if (addonApkFile.exists()) {
					addonApkFile.setWritable(true)
					addonApkFile.delete()
				}
				if (!tempFile.renameTo(addonApkFile)) {
					tempFile.copyTo(addonApkFile, overwrite = true)
					tempFile.delete()
				}
				// Required on Android 14+ (targetSdk >= 34): dynamic code files must be read-only.
				addonApkFile.setReadOnly()
				prefs.edit {
					putBoolean(KEY_ENABLED, true)
					putString(KEY_VERSION, release.tagName)
				}
				loadEngineLocked() ?: throw IllegalStateException("Failed to initialize downloaded novel addon")
			}
			refreshState()
			release.tagName
		}.onFailure { err ->
			Log.e(TAG, "Novel addon install failed", err)
			_status.value = NovelAddonStatus.Error(err.message ?: "Download failed")
		}
	}

	fun uninstall() {
		synchronized(this) {
			unloadLocked()
			if (addonApkFile.exists()) {
				addonApkFile.setWritable(true)
				addonApkFile.delete()
			}
			prefs.edit {
				putBoolean(KEY_ENABLED, false)
				remove(KEY_VERSION)
			}
		}
		refreshState()
	}

	private fun loadEngineLocked(): NovelAddonEngine? {
		if (!addonApkFile.exists()) return null
		return runCatching {
			if (addonApkFile.canWrite()) {
				addonApkFile.setReadOnly()
			}
			val loader = PathClassLoader(addonApkFile.absolutePath, context.classLoader)
			val entryClass = loader.loadClass(NovelAddonConstants.ENTRY_POINT_CLASS)
			val entry = entryClass.getDeclaredConstructor().newInstance() as NovelAddonEntryPoint
			if (entry.apiVersion != NovelAddonConstants.ADDON_API_VERSION) {
				throw IllegalStateException(
					"Incompatible novel addon API v${entry.apiVersion} (expected v${NovelAddonConstants.ADDON_API_VERSION})",
				)
			}
			addonDataDir.mkdirs()
			val hostBridge = object : NovelHostBridge {
				override val appContext: Context = context.applicationContext
				override val httpClient: OkHttpClient = this@NovelAddonManager.httpClient
				override val addonDataDir: File = this@NovelAddonManager.addonDataDir
				override fun log(tag: String, message: String, error: Throwable?) {
					if (error != null) Log.e(tag, message, error) else Log.d(tag, message)
				}
			}
			val engine = entry.createEngine(hostBridge)
			activeClassLoader = loader
			activeEngine = engine
			engine
		}.onFailure { err ->
			Log.e(TAG, "Failed to load novel addon", err)
			_status.value = NovelAddonStatus.Error(err.message ?: "Failed to load novel addon")
		}.getOrNull()
	}

	private fun unloadLocked() {
		runCatching { activeEngine?.close() }
		activeEngine = null
		activeClassLoader = null
	}

	private data class ReleaseInfo(
		val tagName: String,
		val apkUrl: String?,
		val checksumsUrl: String?,
	)

	private fun fetchLatestRelease(): ReleaseInfo {
		val req = Request.Builder()
			.url(NovelAddonConstants.GITHUB_RELEASES_API)
			.header("Accept", "application/vnd.github+json")
			.build()
		httpClient.newCall(req).execute().use { resp ->
			if (!resp.isSuccessful) throw IOException("GitHub API returned HTTP ${resp.code}")
			val json = JSONObject(resp.body?.string().orEmpty())
			val tagName = json.optString("tag_name", "v1.0.0")
			val assets = json.optJSONArray("assets")
			var apkUrl: String? = null
			var checksumsUrl: String? = null
			if (assets != null) {
				for (i in 0 until assets.length()) {
					val a = assets.getJSONObject(i)
					val name = a.optString("name")
					val url = a.optString("browser_download_url")
					when {
						name == NovelAddonConstants.ASSET_APK_NAME || name.endsWith(".apk") -> apkUrl = url
						name == NovelAddonConstants.ASSET_CHECKSUMS_NAME -> checksumsUrl = url
					}
				}
			}
			return ReleaseInfo(tagName = tagName, apkUrl = apkUrl, checksumsUrl = checksumsUrl)
		}
	}

	private fun fetchExpectedSha256(url: String): String? {
		val req = Request.Builder().url(url).build()
		return runCatching {
			httpClient.newCall(req).execute().use { resp ->
				if (!resp.isSuccessful) return null
				val body = resp.body?.string().orEmpty()
				body.lineSequence()
					.map { it.trim() }
					.firstOrNull { it.contains(NovelAddonConstants.ASSET_APK_NAME) || it.contains(".apk") }
					?.split(Regex("\\s+"))
					?.firstOrNull()
					?.takeIf { it.length == 64 }
			}
		}.getOrNull()
	}

	private fun downloadFile(url: String, dest: File, onProgress: (Float) -> Unit) {
		val req = Request.Builder().url(url).build()
		httpClient.newCall(req).execute().use { resp ->
			if (!resp.isSuccessful) throw IOException("Download failed: HTTP ${resp.code}")
			val body = resp.body ?: throw IOException("Empty response body")
			val total = body.contentLength()
			var readTotal = 0L
			body.byteStream().use { input ->
				dest.outputStream().use { output ->
					val buf = ByteArray(16 * 1024)
					while (true) {
						val n = input.read(buf)
						if (n <= 0) break
						output.write(buf, 0, n)
						readTotal += n
						if (total > 0) {
							onProgress((readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f))
						}
					}
				}
			}
		}
	}

	private fun sha256Hex(file: File): String {
		val digest = MessageDigest.getInstance("SHA-256")
		file.inputStream().use { input ->
			val buf = ByteArray(16 * 1024)
			while (true) {
				val n = input.read(buf)
				if (n <= 0) break
				digest.update(buf, 0, n)
			}
		}
		return digest.digest().joinToString("") { "%02x".format(it) }
	}

	companion object {
		private const val TAG = "NovelAddonManager"
		private const val PREFS_NAME = "kuroha_novel_addon"
		private const val KEY_ENABLED = "enabled"
		private const val KEY_VERSION = "version"

		@Volatile
		private var instance: NovelAddonManager? = null

		fun getInstanceOrNull(): NovelAddonManager? = instance

		fun getSourceByName(name: String): NovelMangaSource? {
			if (name == NovelMangaSource.LOCAL_EPUB.name) return NovelMangaSource.LOCAL_EPUB
			if (!name.startsWith(NovelMangaSource.PREFIX)) return null
			val pluginId = name.removePrefix(NovelMangaSource.PREFIX)
			val mgr = instance ?: return null
			return mgr.installedSources.value.firstOrNull { it.pluginId == pluginId }
				?: mgr.getEngineOrNull()?.getInstalledPlugins()?.firstOrNull { it.id == pluginId }?.let {
					NovelMangaSource(
						pluginId = it.id,
						displayName = it.name,
						lang = it.lang,
						iconUrl = it.iconUrl,
						siteUrl = it.site,
					)
				}
		}
	}
}
