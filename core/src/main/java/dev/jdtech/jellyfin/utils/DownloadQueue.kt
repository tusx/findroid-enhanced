package dev.jdtech.jellyfin.utils

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.jdtech.jellyfin.database.ServerDatabaseDao
import dev.jdtech.jellyfin.models.DownloadQueueEntry
import dev.jdtech.jellyfin.models.FindroidEpisode
import dev.jdtech.jellyfin.models.FindroidItem
import dev.jdtech.jellyfin.models.isDownloaded
import dev.jdtech.jellyfin.settings.domain.AppPreferences
import dev.jdtech.jellyfin.work.DownloadQueueWorker
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class DownloadQueue
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val database: ServerDatabaseDao,
    private val preferences: AppPreferences,
    private val downloader: Downloader,
    private val workManager: WorkManager,
) {
    private val mutex = Mutex()

    private suspend fun account(): Pair<String, UUID>? {
        val server = preferences.getValue(preferences.currentServer) ?: return null
        return database.getServerCurrentUser(server)?.let { server to it.id }
    }

    suspend fun entries(): List<DownloadQueueEntry> {
        val (server, user) = account() ?: return emptyList()
        return database.getDownloadQueueEntries(server, user)
    }

    suspend fun entry(itemId: UUID): DownloadQueueEntry? {
        val (server, user) = account() ?: return null
        return database.getDownloadQueueEntry(server, user, itemId)
    }

    suspend fun enqueue(items: List<FindroidItem>, storageIndex: Int): Int = mutex.withLock {
        val (server, user) = account() ?: error("Select a Jellyfin server and user first")
        require(storageIndex >= 0)
        val now = System.currentTimeMillis()
        var count = 0
        items
            .distinctBy { it.id }
            .forEachIndexed { index, item ->
                if (item.isDownloaded() || (item is FindroidEpisode && item.missing))
                    return@forEachIndexed
                val existing = database.getDownloadQueueEntry(server, user, item.id)
                if (
                    existing?.state in listOf(DownloadQueueEntry.QUEUED, DownloadQueueEntry.RUNNING)
                )
                    return@forEachIndexed
                if (existing != null) cleanupIncomplete(item.id)
                database.putDownloadQueueEntry(
                    DownloadQueueEntry(
                        serverId = server,
                        userId = user,
                        itemId = item.id,
                        seasonId = (item as? FindroidEpisode)?.seasonId,
                        kind = if (item is FindroidEpisode) "Episode" else "Movie",
                        title =
                            if (item is FindroidEpisode) item.seriesName + " · " + item.name
                            else item.name,
                        storageIndex = storageIndex,
                        createdAt = now,
                        position = index,
                    ),
                )
                count++
            }
        if (count > 0) schedule()
        count
    }

    suspend fun cancel(item: FindroidItem) {
        cancelById(item.id)
    }

    private suspend fun preserveCompleted(row: DownloadQueueEntry): Boolean {
        val sources = database.getSources(row.itemId)
        val present = sources.any {
            !it.path.endsWith(".download") &&
                java.io.File(it.path).isFile &&
                java.io.File(it.path).length() > 0L
        }
        val id = row.downloadId ?: sources.firstOrNull { it.path.endsWith(".download") }?.downloadId
        if (present || (id != null && finalizeDownload(context, database, id))) {
            database.getSources(row.itemId).forEach { source ->
                cleanupIncompleteStreams(source.id)
            }
            database.putDownloadQueueEntry(
                row.copy(state = DownloadQueueEntry.COMPLETED, error = null),
            )
            return true
        }
        return false
    }

    suspend fun cancelSeason(seasonId: UUID) = mutex.withLock {
        entries()
            .filter {
                it.seasonId == seasonId &&
                    it.state in
                        listOf(
                            DownloadQueueEntry.QUEUED,
                            DownloadQueueEntry.RUNNING,
                            DownloadQueueEntry.FAILED,
                            DownloadQueueEntry.COMPLETED,
                        )
            }
            .forEach { row ->
                if (!preserveCompleted(row)) {
                    database.putDownloadQueueEntry(row.copy(state = DownloadQueueEntry.CANCELLED))
                    cleanupIncomplete(row.itemId)
                }
            }
        schedule()
    }

    private suspend fun cleanupIncompleteStreams(sourceId: String) {
        val manager = context.getSystemService(android.app.DownloadManager::class.java)
        database
            .getMediaStreamsBySourceId(sourceId)
            .filter { it.path.endsWith(".download") }
            .forEach { stream ->
                val streamDownloadId = stream.downloadId
                if (
                    streamDownloadId != null &&
                        finalizeDownload(context, database, streamDownloadId)
                )
                    return@forEach
                stream.downloadId?.let { manager.remove(it) }
                java.io.File(stream.path).delete()
                database.deleteMediaStream(stream.id)
            }
    }

    private suspend fun cleanupIncomplete(itemId: UUID) {
        val manager = context.getSystemService(android.app.DownloadManager::class.java)
        database
            .getSources(itemId)
            .filter { it.path.endsWith(".download") }
            .forEach { source ->
                // A completion broadcast may race with the user's cancel action.
                val sourceDownloadId = source.downloadId
                if (
                    sourceDownloadId != null &&
                        finalizeDownload(context, database, sourceDownloadId)
                )
                    return@forEach
                source.downloadId?.let { manager.remove(it) }
                java.io.File(source.path).delete()
                database.getMediaStreamsBySourceId(source.id).forEach { stream ->
                    stream.downloadId?.let { manager.remove(it) }
                    java.io.File(stream.path).delete()
                }
                database.deleteMediaStreamsBySourceId(source.id)
                database.deleteSource(source.id)
            }
    }

    suspend fun cancelById(itemId: UUID) = mutex.withLock {
        val row = entry(itemId) ?: return@withLock
        if (preserveCompleted(row)) return@withLock
        database.putDownloadQueueEntry(row.copy(state = DownloadQueueEntry.CANCELLED))
        cleanupIncomplete(itemId)
        schedule()
    }

    suspend fun retry(itemId: UUID) = mutex.withLock {
        val row = entry(itemId) ?: return@withLock
        if (row.state != DownloadQueueEntry.FAILED) return@withLock
        cleanupIncomplete(itemId)
        database.putDownloadQueueEntry(
            row.copy(
                state = DownloadQueueEntry.QUEUED,
                downloadId = null,
                attempts = 0,
                error = null,
                createdAt = System.currentTimeMillis(),
            ),
        )
        schedule()
    }

    fun schedule(delaySeconds: Long = 0) {
        val network =
            if (preferences.getValue(preferences.downloadOverMobileData)) NetworkType.CONNECTED
            else NetworkType.UNMETERED
        val request =
            OneTimeWorkRequestBuilder<DownloadQueueWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .build()
        workManager.enqueueUniqueWork(
            "download_queue",
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request,
        )
    }
}
