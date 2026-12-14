package org.koitharu.kotatsu.list.ui.config

import dagger.hilt.android.lifecycle.HiltViewModel
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.LibraryGridStyle
import org.koitharu.kotatsu.core.ui.BaseViewModel
import javax.inject.Inject

@HiltViewModel
class GridStylePickerViewModel @Inject constructor(
	private val settings: AppSettings,
) : BaseViewModel() {

	var gridStyle: LibraryGridStyle
		get() = settings.gridStyle
		set(value) {
			settings.gridStyle = value
		}
}
