package dev.jdtech.jellyfin.models

import androidx.room3.Entity
import java.util.UUID

@Entity(tableName = "download_queue", primaryKeys = ["serverId", "userId", "itemId"])
data class DownloadQueueEntry(
    val serverId: String,
    val userId: UUID,
    val itemId: UUID,
    val seasonId: UUID?,
    val kind: String,
    val title: String,
    val storageIndex: Int,
    val createdAt: Long,
    val position: Int,
    val state: String = QUEUED,
    val downloadId: Long? = null,
    val attempts: Int = 0,
    val error: String? = null,
) {
    companion object {
        const val QUEUED = "queued"
        const val RUNNING = "running"
        const val COMPLETED = "completed"
        const val FAILED = "failed"
        const val CANCELLED = "cancelled"
    }
}
