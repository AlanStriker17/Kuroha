package org.koitharu.kotatsu.settings.sourceactivitylog

import org.koitharu.kotatsu.core.db.entity.SourceActivityEntity
import org.koitharu.kotatsu.list.ui.model.ListModel

data class SourceActivityLogItem(
	val host: String,
	val status: Int,
	val latencyMs: Long,
	val errorType: String?,
	val timestamp: Long,
) : ListModel {

	override fun areItemsTheSame(other: ListModel): Boolean {
		return other is SourceActivityLogItem &&
			other.host == host &&
			other.status == status &&
			other.timestamp == timestamp
	}
}
