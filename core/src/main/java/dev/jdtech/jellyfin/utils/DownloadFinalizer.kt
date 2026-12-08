package dev.jdtech.jellyfin.utils

import android.app.DownloadManager
import android.content.Context
import dev.jdtech.jellyfin.database.ServerDatabaseDao

/** DOWNLOAD_COMPLETE also reports failures. Only successful, present files become playable. */
suspend fun finalizeDownload(
    context: Context,
    database: ServerDatabaseDao,
    downloadId: Long,
): Boolean {
    val manager = context.getSystemService(DownloadManager::class.java)
    val expected =
        manager.query(DownloadManager.Query().setFilterById(downloadId)).use { cursor ->
            if (
                !cursor.moveToFirst() ||
                    cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) !=
                        DownloadManager.STATUS_SUCCESSFUL
            )
                return false
            cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
        }
    val source = database.getSourceByDownloadId(downloadId)
    val stream = if (source == null) database.getMediaStreamByDownloadId(downloadId) else null
    val path = source?.path ?: stream?.path ?: return false
    val destination = finalizeDownloadedFile(path, expected.takeIf { it > 0L }) ?: return false
    if (source != null) database.setSourcePath(source.id, destination.path)
    else if (stream != null) database.setMediaStreamPath(stream.id, destination.path)
    return true
}
