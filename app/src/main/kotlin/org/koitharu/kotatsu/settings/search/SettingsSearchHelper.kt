package org.koitharu.kotatsu.settings.search

import android.annotation.SuppressLint
import android.content.Context
import androidx.annotation.XmlRes
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceScreen
import androidx.preference.get
import dagger.Reusable
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.backups.ui.periodical.PeriodicalBackupSettingsFragment
import org.koitharu.kotatsu.core.LocalizedAppContext
import org.koitharu.kotatsu.settings.AccountsSettingsFragment
import org.koitharu.kotatsu.settings.AppearanceSettingsFragment
import org.koitharu.kotatsu.settings.BackupSettingsFragment
import org.koitharu.kotatsu.settings.DownloadsSettingsFragment
import org.koitharu.kotatsu.settings.EInkSettingsFragment
import org.koitharu.kotatsu.settings.NetworkSettingsFragment
import org.koitharu.kotatsu.settings.NotificationsSettingsFragment
import org.koitharu.kotatsu.settings.PrivacySettingsFragment
import org.koitharu.kotatsu.settings.ProxySettingsFragment
import org.koitharu.kotatsu.settings.ReaderSettingsFragment
import org.koitharu.kotatsu.settings.ServicesSettingsFragment
import org.koitharu.kotatsu.settings.StorageAndNetworkSettingsFragment
import org.koitharu.kotatsu.settings.SuggestionsSettingsFragment
import org.koitharu.kotatsu.settings.about.AboutSettingsFragment
import org.koitharu.kotatsu.settings.discord.DiscordSettingsFragment
import org.koitharu.kotatsu.settings.sources.SourcesSettingsFragment
import org.koitharu.kotatsu.settings.tracker.TrackerSettingsFragment
import org.koitharu.kotatsu.settings.userdata.BackupsSettingsFragment
import org.koitharu.kotatsu.settings.userdata.storage.DataCleanupSettingsFragment
import org.koitharu.kotatsu.sourcescore.ui.CommunitySettingsFragment
import javax.inject.Inject

@Reusable
@SuppressLint("RestrictedApi")
class SettingsSearchHelper @Inject constructor(
	@LocalizedAppContext private val context: Context,
) {

	fun inflatePreferences(): List<SettingsItem> {
		val preferenceManager = PreferenceManager(context)
		val result = ArrayList<SettingsItem>()
		val reader = listOf(context.getString(R.string.reader_settings))
		val downloads = listOf(context.getString(R.string.downloads_and_storage))
		val backups = listOf(context.getString(R.string.backup_restore))
		val accounts = listOf(context.getString(R.string.accounts_and_sync))
		val network = listOf(context.getString(R.string.network))
		preferenceManager.inflateTo(result, R.xml.pref_reader, emptyList(), ReaderSettingsFragment::class.java)
		preferenceManager.inflateTo(result, R.xml.pref_reader_eink, reader, EInkSettingsFragment::class.java)
		preferenceManager.inflateTo(result, R.xml.pref_appearance, emptyList(), AppearanceSettingsFragment::class.java)
		preferenceManager.inflateTo(result, R.xml.pref_sources, emptyList(), SourcesSettingsFragment::class.java)
		preferenceManager.inflateTo(result, R.xml.pref_suggestions, emptyList(), SuggestionsSettingsFragment::class.java)
		preferenceManager.inflateTo(result, R.xml.pref_tracker, emptyList(), TrackerSettingsFragment::class.java)
		preferenceManager.inflateTo(result, R.xml.pref_downloads, emptyList(), DownloadsSettingsFragment::class.java)
		preferenceManager.inflateTo(result, R.xml.pref_data_cleanup, downloads, DataCleanupSettingsFragment::class.java)
		preferenceManager.inflateTo(result, R.xml.pref_backups, emptyList(), BackupsSettingsFragment::class.java)
		preferenceManager.inflateTo(result, R.xml.pref_backup_periodic, backups, PeriodicalBackupSettingsFragment::class.java)
		preferenceManager.inflateTo(result, R.xml.pref_accounts, emptyList(), AccountsSettingsFragment::class.java)
		preferenceManager.inflateTo(result, R.xml.pref_community, accounts, CommunitySettingsFragment::class.java)
		preferenceManager.inflateTo(result, R.xml.pref_discord, accounts, DiscordSettingsFragment::class.java)
		preferenceManager.inflateTo(result, R.xml.pref_notifications, emptyList(), NotificationsSettingsFragment::class.java)
		preferenceManager.inflateTo(result, R.xml.pref_privacy, emptyList(), PrivacySettingsFragment::class.java)
		preferenceManager.inflateTo(result, R.xml.pref_network, emptyList(), NetworkSettingsFragment::class.java)
		preferenceManager.inflateTo(result, R.xml.pref_proxy, network, ProxySettingsFragment::class.java)
		preferenceManager.inflateTo(result, R.xml.pref_about, emptyList(), AboutSettingsFragment::class.java)
		addComposeOnlySettings(result)
		return result
	}

	private fun addComposeOnlySettings(result: MutableList<SettingsItem>) {
		val existing = HashSet<String>(result.size)
		for (item in result) {
			existing += "${item.fragmentClass.name}|${item.title.toString().lowercase()}"
		}

		fun addItem(
			key: String,
			titleRes: Int,
			summaryRes: Int = 0,
			breadcrumbs: List<String>,
			fragmentClass: Class<out Fragment>,
			extraKeywords: String = "",
		) {
			val title = context.getString(titleRes)
			val sig = "${fragmentClass.name}|${title.lowercase()}"
			if (!existing.add(sig)) return
			val summary = if (summaryRes != 0) context.getString(summaryRes) else null
			val kw = (buildKeywords(key, fragmentClass) + " " + extraKeywords).trim()
			result.add(
				SettingsItem(
					key = key,
					title = title,
					breadcrumbs = breadcrumbs,
					fragmentClass = fragmentClass,
					summary = summary,
					keywords = kw,
				),
			)
		}

		fun addLiteralItem(
			key: String,
			title: String,
			summary: String? = null,
			breadcrumbs: List<String>,
			fragmentClass: Class<out Fragment>,
			extraKeywords: String = "",
		) {
			val sig = "${fragmentClass.name}|${title.lowercase()}"
			if (!existing.add(sig)) return
			val kw = (buildKeywords(key, fragmentClass) + " " + extraKeywords).trim()
			result.add(
				SettingsItem(
					key = key,
					title = title,
					breadcrumbs = breadcrumbs,
					fragmentClass = fragmentClass,
					summary = summary,
					keywords = kw,
				),
			)
		}

		val appearance = listOf(context.getString(R.string.appearance))
		val reader = listOf(context.getString(R.string.reader_settings))
		val sources = listOf(context.getString(R.string.remote_sources))
		val tracker = listOf(context.getString(R.string.check_for_new_chapters))
		val downloads = listOf(context.getString(R.string.downloads_and_storage))
		val backups = listOf(context.getString(R.string.backup_restore))
		val services = listOf(context.getString(R.string.accounts_and_sync))
		val privacy = listOf(context.getString(R.string.privacy))
		val network = listOf(context.getString(R.string.network))
		val about = listOf(context.getString(R.string.about))

		// Appearance (Compose)
		addItem("ui_scale", R.string.ui_scale, 0, appearance, AppearanceSettingsFragment::class.java, "display size dpi zoom text font scale ui density")
		addItem("app_icon", R.string.app_icon, 0, appearance, AppearanceSettingsFragment::class.java, "launcher icon logo badge")
		addItem("haptic_feedback", R.string.haptic_feedback, R.string.haptic_feedback_summary, appearance, AppearanceSettingsFragment::class.java, "vibration touch tactile feedback")
		addItem("hide_status_bar", R.string.hide_status_bar, R.string.hide_status_bar_summary, appearance, AppearanceSettingsFragment::class.java, "fullscreen top bar clock statusbar")
		addItem("bar_blur", R.string.bar_blur, R.string.bar_blur_summary, appearance, AppearanceSettingsFragment::class.java, "blur glass translucent frosted bottom bar")
		addItem("use_legacy_navigation_bar", R.string.use_legacy_navigation_bar, R.string.use_legacy_navigation_bar_summary, appearance, AppearanceSettingsFragment::class.java, "bottom bar floating pill classic navbar")
		addItem("details_appearance", R.string.details_appearance, R.string.details_appearance_summary, appearance, AppearanceSettingsFragment::class.java, "manga page backdrop cover layout")
		addItem("list_checkpoint_settings", R.string.list_checkpoint_settings, R.string.list_checkpoint_settings_summary, appearance, AppearanceSettingsFragment::class.java, "scroll jump back position button")

		// Reader (Compose)
		addItem("title_tap_to_read", R.string.title_tap_to_read, R.string.title_tap_to_read_summary, reader, ReaderSettingsFragment::class.java, "open chapter direct read")
		addItem("duplicates_check", R.string.duplicates_check, R.string.duplicates_check_summary, reader, ReaderSettingsFragment::class.java, "duplicate chapters skip")
		addItem("double_tap_zoom", R.string.double_tap_zoom, R.string.double_tap_zoom_summary, reader, ReaderSettingsFragment::class.java, "zoom tap magnify")
		addItem("two_page_layout", R.string.two_page_layout, 0, reader, ReaderSettingsFragment::class.java, "double page spread dual")
		addItem("auto_double_foldable", R.string.auto_double_foldable, 0, reader, ReaderSettingsFragment::class.java, "foldable tablet spread two page")
		addItem("reader_upscale", R.string.reader_upscale, R.string.reader_upscale_summary, reader, ReaderSettingsFragment::class.java, "sharpness resolution hd scale")
		addItem("chapter_jump_setting", R.string.chapter_jump_setting_title, R.string.chapter_jump_setting_summary, reader, ReaderSettingsFragment::class.java, "skip next previous chapter")
		addItem("rotate_wide_pages", R.string.rotate_wide_pages, R.string.rotate_wide_pages_summary, reader, ReaderSettingsFragment::class.java, "landscape spread orientation rotate")

		// Sources & Extensions (Compose)
		addItem("extensions_catalog", R.string.extensions_catalog, 0, sources, SourcesSettingsFragment::class.java, "mihon tachiyomi extensions plugins install repo")
		addItem("extensions_default_sort", R.string.extensions_default_sort, R.string.extensions_default_sort_summary, sources, SourcesSettingsFragment::class.java, "extension sort order")
		addItem("ext_update_notifications", R.string.ext_update_notifications_title, R.string.ext_update_notifications_summary, sources, SourcesSettingsFragment::class.java, "extension update alert")
		addLiteralItem("migrate_sources", "Migrate sources & extensions", "Move favorites and history from any broken source or extension to working ones", sources, SourcesSettingsFragment::class.java, "migration broken transfer move")
		addLiteralItem("sources_items_per_row", "Items per row", null, sources, SourcesSettingsFragment::class.java, "columns grid density")

		// Tracker (Compose)
		addItem("only_using_wifi", R.string.only_using_wifi, R.string.tracker_wifi_only_summary, tracker, TrackerSettingsFragment::class.java, "wifi mobile data metered")
		addItem("feed_swipe_gestures", R.string.feed_swipe_gestures, R.string.feed_swipe_gestures_summary, tracker, TrackerSettingsFragment::class.java, "swipe feed mark read")
		addItem("feed_counter_dot", R.string.feed_counter_dot, R.string.feed_counter_dot_summary, tracker, TrackerSettingsFragment::class.java, "badge unread dot counter")
		addItem("failed_checks_notification", R.string.failed_checks_notification, R.string.failed_checks_notification_summary, tracker, TrackerSettingsFragment::class.java, "error failed update alert")
		addItem("smart_update", R.string.smart_update, 0, tracker, TrackerSettingsFragment::class.java, "smart update skip completed")

		// Downloads / Backups / Privacy / Services / Network / About (Compose)
		addItem("rebuild_downloads_index", R.string.rebuild_downloads_index, R.string.rebuild_downloads_index_summary, downloads, DownloadsSettingsFragment::class.java, "reindex local scans repair")
		addItem("restore_from_tachiyomi", R.string.restore_from_tachiyomi, R.string.restore_tachiyomi_summary, backups, BackupSettingsFragment::class.java, "tachiyomi mihon import backup")
		addItem("migrate_from_kotatsu", R.string.migrate_from_kotatsu, 0, backups, BackupSettingsFragment::class.java, "kotatsu import restore")
		addItem("export_to_mihon", R.string.export_to_mihon, R.string.export_to_mihon_summary, backups, BackupSettingsFragment::class.java, "mihon tachiyomi export backup")
		addItem("require_unlock", R.string.require_unlock, R.string.require_unlock_summary, privacy, PrivacySettingsFragment::class.java, "app lock pin biometric fingerprint security")
		addItem("eye_reminder", R.string.eye_reminder, 0, services, ServicesSettingsFragment::class.java, "break health rest eyes timer")
		addItem("sync_progress_from_tracking", R.string.sync_progress_from_tracking, R.string.sync_progress_from_tracking_summary, services, ServicesSettingsFragment::class.java, "mal anilist kitsu tracker sync")
		addItem("bulk_track", R.string.bulk_track, R.string.bulk_track_summary, services, ServicesSettingsFragment::class.java, "batch link mal anilist")
		addItem("syncyomi", R.string.syncyomi, 0, services, ServicesSettingsFragment::class.java, "syncyomi cloud sync")
		addItem("discord_rpc", R.string.discord_rpc, R.string.discord_rpc_summary, services, ServicesSettingsFragment::class.java, "discord rich presence status")
		addItem("adblock", R.string.adblock, R.string.adblock_summary, network, StorageAndNetworkSettingsFragment::class.java, "ads blocker webview filter")
		addItem("user_agent", R.string.user_agent, 0, network, StorageAndNetworkSettingsFragment::class.java, "browser header ua webview")
		addItem("check_for_updates", R.string.check_for_updates, 0, about, AboutSettingsFragment::class.java, "app update version release")
		addItem("export_log", R.string.export_log, R.string.export_log_summary, about, AboutSettingsFragment::class.java, "debug logs crash report")
		addItem("developer_testing_tools", R.string.developer_testing_tools, R.string.developer_testing_tools_summary, about, AboutSettingsFragment::class.java, "dev debug test")
	}

	private fun PreferenceManager.inflateTo(
		result: MutableList<SettingsItem>,
		@XmlRes resId: Int,
		breadcrumbs: List<String>,
		fragmentClass: Class<out Fragment>,
	) {
		val screen = inflateFromResource(context, resId, null)
		val screenTitle = screen.title?.toString()
		screen.inflateTo(
			result = result,
			breadcrumbs = if (screenTitle.isNullOrEmpty()) breadcrumbs else breadcrumbs + screenTitle,
			fragmentClass = fragmentClass,
		)
	}

	private fun PreferenceGroup.inflateTo(
		result: MutableList<SettingsItem>,
		breadcrumbs: List<String>,
		fragmentClass: Class<out Fragment>,
	): Unit = repeat(preferenceCount) { i ->
		val pref = this[i]
		if (pref is PreferenceCategory) {
			pref.inflateTo(result, breadcrumbs, fragmentClass)
		} else if (pref is PreferenceScreen && pref.preferenceCount > 0) {
			val screenTitle = pref.title?.toString()
			pref.inflateTo(
				result = result,
				breadcrumbs = if (screenTitle.isNullOrEmpty()) breadcrumbs else breadcrumbs + screenTitle,
				fragmentClass = fragmentClass,
			)
		} else if (pref.isVisible) {
			val key = pref.key ?: return@repeat
			val title = pref.title ?: return@repeat
			val rawSummary = pref.summary?.toString()?.trim()
			val cleanSummary = rawSummary?.takeIf {
				it.isNotEmpty() && !it.contains("%s") && !it.contains("%d") && !it.contains("%1$")
			}
			result.add(
				SettingsItem(
					key = key,
					title = title,
					breadcrumbs = breadcrumbs,
					fragmentClass = fragmentClass,
					summary = cleanSummary,
					keywords = buildKeywords(key, fragmentClass),
				),
			)
		}
	}

	private fun buildKeywords(key: String, fragmentClass: Class<out Fragment>): String {
		val k = key.lowercase()
		val parts = ArrayList<String>(4)
		parts += k.replace('_', ' ').replace('-', ' ')
		KEY_SYNONYMS.forEach { (needle, synonyms) ->
			if (k.contains(needle)) {
				parts += synonyms
			}
		}
		FRAGMENT_SYNONYMS[fragmentClass]?.let { parts += it }
		return parts.joinToString(" ")
	}

	private companion object {
		val KEY_SYNONYMS = listOf(
			"theme" to "dark light black amoled oled night mode appearance style",
			"amoled" to "black dark oled pure true night theme",
			"color" to "accent palette dynamic material you wallpaper scheme tint",
			"blur" to "glass translucent frosted bar background",
			"nav" to "navigation bottom bar tabs pinned floating",
			"grid" to "columns covers cards layout list size",
			"list_mode" to "grid cards compact detailed layout view",
			"reader" to "manga reading page viewer webtoon vertical rtl ltr",
			"webtoon" to "vertical scroll long strip manhwa",
			"double" to "two page spread landscape dual",
			"volume" to "keys buttons hardware turn page",
			"tap" to "touch zones gestures click",
			"zoom" to "scale crop margins borders fit",
			"brightness" to "dim screen light glare",
			"screen" to "awake timeout display cutout notch fullscreen",
			"eink" to "e-ink kindle boox monochrome refresh",
			"download" to "offline save storage folder sd card queue parallel",
			"cache" to "clear clean storage space memory temp thumbnails",
			"storage" to "space folder path directory sd card cleanup",
			"backup" to "restore export import json zip file save",
			"sync" to "cloud account server merge library",
			"tracker" to "update check new chapters interval background",
			"notif" to "alerts push sound vibrate badge channel",
			"incognito" to "private history anonymous secret",
			"password" to "lock pin passcode security fingerprint biometric protect",
			"secure" to "screenshot screen capture privacy hide recents",
			"nsfw" to "18+ adult mature explicit filter hide",
			"proxy" to "vpn socks http host port bypass",
			"doh" to "dns cloudflare quad9 adguard network bypass",
			"ssl" to "certificate https bypass security",
			"source" to "extension catalog repo site mirror",
			"webview" to "browser web open link external",
			"browser" to "webview web open link external",
			"discord" to "rpc rich presence status activity",
			"update" to "version release apk check latest",
			"locale" to "language translation region",
			"lang" to "language locale translation",
			"icon" to "launcher logo badge app",
		)

		val FRAGMENT_SYNONYMS: Map<Class<out Fragment>, String> = mapOf(
			AppearanceSettingsFragment::class.java to "ui theme look style display dark light black amoled color",
			ReaderSettingsFragment::class.java to "reading manga pages viewer webtoon controls",
			EInkSettingsFragment::class.java to "e-ink reader monochrome",
			SourcesSettingsFragment::class.java to "extensions repos sites catalog",
			SuggestionsSettingsFragment::class.java to "recommendations similar discover",
			TrackerSettingsFragment::class.java to "updates chapters check",
			DownloadsSettingsFragment::class.java to "offline storage save folder",
			DataCleanupSettingsFragment::class.java to "cache clear clean delete storage",
			BackupsSettingsFragment::class.java to "backup restore export import",
			PeriodicalBackupSettingsFragment::class.java to "auto scheduled backup",
			AccountsSettingsFragment::class.java to "sync mal anilist kitsu shikimori scrobble tracking",
			CommunitySettingsFragment::class.java to "community ratings scores reviews",
			DiscordSettingsFragment::class.java to "discord rpc rich presence",
			NotificationsSettingsFragment::class.java to "alerts push sound channel",
			PrivacySettingsFragment::class.java to "security lock pin incognito private",
			NetworkSettingsFragment::class.java to "internet dns doh cloudflare wifi",
			ProxySettingsFragment::class.java to "proxy vpn socks http",
			AboutSettingsFragment::class.java to "version license github updates info",
		)
	}
}
