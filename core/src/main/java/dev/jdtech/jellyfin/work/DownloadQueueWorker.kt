package dev.jdtech.jellyfin.work

import android.app.DownloadManager
import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.jdtech.jellyfin.api.JellyfinApi
import dev.jdtech.jellyfin.database.ServerDatabaseDao
import dev.jdtech.jellyfin.models.DownloadQueueEntry
import dev.jdtech.jellyfin.models.FindroidSourceType
import dev.jdtech.jellyfin.repository.JellyfinRepositoryImpl
import dev.jdtech.jellyfin.settings.domain.AppPreferences
import dev.jdtech.jellyfin.utils.DownloadQueue
import dev.jdtech.jellyfin.utils.DownloaderImpl
import dev.jdtech.jellyfin.utils.finalizeDownload
import java.io.File
import kotlinx.coroutines.CancellationException
import timber.log.Timber

@HiltWorker
class DownloadQueueWorker
@AssistedInject
constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val database: ServerDatabaseDao,
    private val preferences: AppPreferences,
    private val queue: DownloadQueue,
) : CoroutineWorker(context, params) {
    private val manager = context.getSystemService(DownloadManager::class.java)

    private suspend fun save(row: DownloadQueueEntry): Boolean =
        database.updateDownloadQueueState(
            row.serverId,
            row.userId,
            row.itemId,
            row.createdAt,
            row.state,
            row.downloadId,
            row.attempts,
            row.error,
        ) > 0

    override suspend fun doWork(): Result {
        // The work chain is unique and serial. Reconcile before starting another episode.
        repeat(50) {
            val row = database.getNextDownloadQueueEntry() ?: return Result.success()
            try {
                val sources = database.getSources(row.itemId)
                if (
                    sources.any {
                        !it.path.endsWith(".download") &&
                            File(it.path).isFile &&
                            File(it.path).length() > 0L
                    }
                ) {
                    save(row.copy(state = DownloadQueueEntry.COMPLETED, error = null))
                    return@repeat
                }
                val pending = sources.firstOrNull { it.path.endsWith(".download") }
                // Recover the tiny enqueue/persist crash window using the previously persisted
                // path.
                var downloadId = row.downloadId ?: pending?.downloadId
                if (downloadId == null && pending != null) {
                    manager.query(DownloadManager.Query()).use { cursor ->
                        while (cursor.moveToNext()) {
                            val uri =
                                cursor.getString(
                                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI),
                                )
                            if (uri != null && android.net.Uri.parse(uri).path == pending.path) {
                                downloadId =
                                    cursor.getLong(
                                        cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID),
                                    )
                                break
                            }
                        }
                    }
                    downloadId?.let { database.insertSource(pending.copy(downloadId = it)) }
                }
                if (downloadId != null) {
                    var status = DownloadManager.STATUS_FAILED
                    var reason = 0
                    manager.query(DownloadManager.Query().setFilterById(downloadId!!)).use { cursor
                        ->
                        if (cursor.moveToFirst()) {
                            status =
                                cursor.getInt(
                                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS),
                                )
                            reason =
                                cursor.getInt(
                                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON),
                                )
                        }
                    }
                    when (status) {
                        DownloadManager.STATUS_PENDING,
                        DownloadManager.STATUS_RUNNING,
                        DownloadManager.STATUS_PAUSED -> {
                            save(
                                row.copy(
                                    state = DownloadQueueEntry.RUNNING,
                                    downloadId = downloadId,
                                ),
                            )
                            queue.schedule(15)
                            return Result.success()
                        }
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            val complete = finalizeDownload(context, database, downloadId!!)
                            save(
                                row.copy(
                                    state =
                                        if (complete) DownloadQueueEntry.COMPLETED
                                        else DownloadQueueEntry.FAILED,
                                    downloadId = downloadId,
                                    error =
                                        if (complete) null
                                        else "Downloaded file is missing or incomplete",
                                ),
                            )
                            return@repeat
                        }
                        else -> {
                            save(
                                row.copy(
                                    state = DownloadQueueEntry.FAILED,
                                    downloadId = downloadId,
                                    error = "Download failed (code " + reason + ")",
                                ),
                            )
                            return@repeat
                        }
                    }
                }
                val user = database.getUser(row.userId)
                val address = database.getServerCurrentAddress(row.serverId)
                if (user == null || user.serverId != row.serverId || address == null) {
                    save(
                        row.copy(
                            state = DownloadQueueEntry.FAILED,
                            error = "The saved server or account is no longer available",
                        ),
                    )
                    return@repeat
                }
                val api =
                    JellyfinApi(
                            context.applicationContext,
                            preferences.getValue(preferences.requestTimeout),
                            preferences.getValue(preferences.connectTimeout),
                            preferences.getValue(preferences.socketTimeout),
                        )
                        .apply {
                            this.api.update(
                                baseUrl = address.address,
                                accessToken = user.accessToken,
                            )
                            userId = user.id
                        }
                val repository = JellyfinRepositoryImpl(context, api, database, preferences)
                val item =
                    if (row.kind == "Episode") repository.getEpisode(row.itemId)
                    else repository.getMovie(row.itemId)
                check(item.canDownload) { "The server does not permit downloading this item" }
                val source =
                    item.sources.firstOrNull { it.type == FindroidSourceType.REMOTE }
                        ?: repository.getMediaSources(item.id, true).first {
                            it.type == FindroidSourceType.REMOTE
                        }
                // Remove failed/preparation-only remnants before a requested retry.
                pending?.let {
                    File(it.path).delete()
                    database.getMediaStreamsBySourceId(it.id).forEach { stream ->
                        stream.downloadId?.let { id -> manager.remove(id) }
                        File(stream.path).delete()
                    }
                    database.deleteMediaStreamsBySourceId(it.id)
                    database.deleteSource(it.id)
                }
                if (!save(row.copy(state = DownloadQueueEntry.RUNNING, error = null))) return@repeat
                val downloader =
                    DownloaderImpl(
                        context,
                        database,
                        repository,
                        preferences,
                        WorkManager.getInstance(context),
                        row.serverId,
                        isCancelled = {
                            val current =
                                database.getDownloadQueueEntry(row.serverId, row.userId, row.itemId)
                            current == null ||
                                current.state == DownloadQueueEntry.CANCELLED ||
                                current.createdAt != row.createdAt
                        },
                    )
                val (id, error) = downloader.downloadItem(item, source.id, row.storageIndex)
                if (id == -1L) {
                    throw IllegalStateException(
                        error?.asString(context.resources) ?: "Download preparation failed",
                    )
                }
                if (
                    !save(
                        row.copy(state = DownloadQueueEntry.RUNNING, downloadId = id, error = null),
                    )
                ) {
                    downloader.cancelDownload(item, id)
                    return@repeat
                }
                queue.schedule(15)
                return Result.success()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Download preparation failed")
                val attempts = row.attempts + 1
                save(
                    row.copy(
                        state =
                            if (attempts < 3) DownloadQueueEntry.QUEUED
                            else DownloadQueueEntry.FAILED,
                        attempts = attempts,
                        error = e.localizedMessage ?: "Download preparation failed",
                    ),
                )
                if (attempts < 3) {
                    queue.schedule(15L * attempts)
                    return Result.success()
                }
            }
        }
        queue.schedule()
        return Result.success()
    }
}
