package org.koitharu.kotatsu.core.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import org.koitharu.kotatsu.core.db.TABLE_SOURCE_ACTIVITY

@Entity(
    tableName = TABLE_SOURCE_ACTIVITY,
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["source_id"]),
    ],
)
data class SourceActivityEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,

    @ColumnInfo(name = "timestamp")
    val timestamp: Long,

    @ColumnInfo(name = "source_id")
    val sourceId: String,

    @ColumnInfo(name = "host")
    val host: String,

    @ColumnInfo(name = "status")
    val status: Int,

    @ColumnInfo(name = "latency_ms")
    val latencyMs: Long,

    @ColumnInfo(name = "error_type")
    val errorType: String? = null,
)
