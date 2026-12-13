package org.koitharu.kotatsu.settings.compose

import androidx.annotation.StringRes
import android.os.Bundle
import androidx.fragment.app.Fragment
import org.koitharu.kotatsu.settings.RootSettingsFragment
import org.koitharu.kotatsu.settings.SettingsActivity

/**
 * Common base for any Compose-hosted settings screen.
 *
 * - Pushes the screen's title up to the host activity's toolbar (phone) or right-pane header
 *   (tablet two-pane) in `onResume`, synchronously — no SideEffect race.
 */
abstract class BaseComposeSettingsFragment(
	@StringRes private val titleId: Int,
) : Fragment() {

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		updateTitle()
	}

	override fun onStart() {
		super.onStart()
		updateTitle()
	}

	override fun onResume() {
		super.onResume()
		updateTitle()
	}

	private fun updateTitle() {
		if (titleId == 0) return
		val host = activity ?: return
		if (this !is RootSettingsFragment && host is SettingsActivity) {
			host.setSectionTitle(getString(titleId))
		} else {
			host.setTitle(titleId)
		}
	}
}
