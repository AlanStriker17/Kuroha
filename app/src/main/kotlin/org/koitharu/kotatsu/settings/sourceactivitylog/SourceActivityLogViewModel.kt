package org.koitharu.kotatsu.settings.sourceactivitylog

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.ui.BaseViewModel
import javax.inject.Inject

@HiltViewModel
class SourceActivityLogViewModel @Inject constructor(
	private val db: MangaDatabase,
) : BaseViewModel() {

	val entries: Flow<List<SourceActivityLogItem>> = flow {
		emit(
			db.getSourceActivityDao()
				.recent(500)
				.map { entry ->
					SourceActivityLogItem(
						host = entry.host,
						status = entry.status,
						latencyMs = entry.latencyMs,
						errorType = entry.errorType,
						timestamp = entry.timestamp,
					)
				}
		)
	}
		.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, emptyList())
}
