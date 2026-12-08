package dev.jdtech.jellyfin.film.presentation.season

import dev.jdtech.jellyfin.core.presentation.downloader.DownloaderState
import dev.jdtech.jellyfin.models.DownloadQueueEntry
import dev.jdtech.jellyfin.models.FindroidEpisode
import dev.jdtech.jellyfin.models.FindroidSeason
import dev.jdtech.jellyfin.models.isDownloaded
import dev.jdtech.jellyfin.utils.summarizeSeasonDownloads
import java.util.UUID

data class SeasonState(
    val season: FindroidSeason? = null,
    val episodes: List<FindroidEpisode> = emptyList(),
    val error: Exception? = null,
    val queueEntries: List<DownloadQueueEntry> = emptyList(),
    val isQueuing: Boolean = false,
    val queueError: String? = null,
    val episodeDownloads: Map<UUID, DownloaderState> = emptyMap(),
    val downloadedEpisodeIds: Set<UUID> = emptySet(),
) {
    val completedIds: Set<UUID>
        get() = downloadedEpisodeIds + episodes.filter { it.isDownloaded() }.map { it.id }

    val activeEntries: List<DownloadQueueEntry>
        get() = queueEntries.filter {
            it.state in listOf(DownloadQueueEntry.QUEUED, DownloadQueueEntry.RUNNING) &&
                it.itemId !in completedIds
        }

    val currentEntry: DownloadQueueEntry?
        get() =
            activeEntries.firstOrNull { it.state == DownloadQueueEntry.RUNNING }
                ?: activeEntries.firstOrNull()

    val hasActiveDownloads: Boolean
        get() = isQueuing || activeEntries.isNotEmpty()

    val downloadProgress
        get() =
            summarizeSeasonDownloads(
                episodes.filter { !it.missing }.map { it.id },
                completedIds,
                episodeDownloads.mapValues { it.value.progress },
            )
}
