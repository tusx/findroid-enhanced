package dev.jdtech.jellyfin.film.presentation.season

import android.app.DownloadManager
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jdtech.jellyfin.core.presentation.downloader.DownloaderState
import dev.jdtech.jellyfin.database.ServerDatabaseDao
import dev.jdtech.jellyfin.models.DownloadQueueEntry
import dev.jdtech.jellyfin.models.UiText
import dev.jdtech.jellyfin.repository.JellyfinRepository
import dev.jdtech.jellyfin.repository.JellyfinRepositoryOfflineImpl
import dev.jdtech.jellyfin.utils.DownloadQueue
import dev.jdtech.jellyfin.utils.DownloadRateEstimator
import dev.jdtech.jellyfin.utils.Downloader
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.model.api.ItemFields

@HiltViewModel
class SeasonViewModel
@Inject
constructor(
    private val repository: JellyfinRepository,
    private val offlineRepository: JellyfinRepositoryOfflineImpl,
    private val queue: DownloadQueue,
    private val downloader: Downloader,
    private val database: ServerDatabaseDao,
) : ViewModel() {
    private var useLocalData = false
    private val itemRepository: JellyfinRepository
        get() = if (useLocalData) offlineRepository else repository

    private val _state = MutableStateFlow(SeasonState())
    val state = _state.asStateFlow()

    private val rates = mutableMapOf<Pair<UUID, Long?>, DownloadRateEstimator>()

    init {
        viewModelScope.launch {
            while (true) {
                if (::seasonId.isInitialized) {
                    try {
                        refreshDownloads()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _state.update { it.copy(queueError = e.localizedMessage) }
                    }
                }
                delay(1000)
            }
        }
    }

    private suspend fun refreshDownloads() =
        withContext(Dispatchers.IO) {
            val rows = queue.entries().filter { it.seasonId == seasonId }
            val episodeIds = _state.value.episodes.map { it.id }
            val sources = episodeIds.associateWith { database.getSources(it) }
            val completed =
                sources
                    .filterValues { items ->
                        items.any {
                            !it.path.endsWith(".download") &&
                                File(it.path).isFile &&
                                File(it.path).length() > 0L
                        }
                    }
                    .keys
            val states = mutableMapOf<UUID, DownloaderState>()
            rows
                .filter {
                    it.itemId !in completed &&
                        it.state in
                            listOf(
                                DownloadQueueEntry.QUEUED,
                                DownloadQueueEntry.RUNNING,
                                DownloadQueueEntry.FAILED,
                            )
                }
                .forEach { row ->
                    val id =
                        row.downloadId
                            ?: sources[row.itemId]
                                ?.firstOrNull { it.path.endsWith(".download") }
                                ?.downloadId
                    val progress = id?.let { downloader.getProgress(it) }
                    val (speed, eta) =
                        rates
                            .getOrPut(row.itemId to id) { DownloadRateEstimator() }
                            .sample(
                                progress?.bytesDownloaded ?: 0L,
                                progress?.totalBytes,
                                SystemClock.elapsedRealtime(),
                                progress?.status == DownloadManager.STATUS_RUNNING,
                            )
                    val status =
                        when {
                            row.state == DownloadQueueEntry.FAILED -> DownloadManager.STATUS_FAILED
                            progress != null -> progress.status
                            else -> DownloadManager.STATUS_PENDING
                        }
                    states[row.itemId] =
                        DownloaderState(
                            status = status,
                            progress = progress?.fraction ?: 0f,
                            progressKnown = progress?.fraction != null,
                            bytesDownloaded = progress?.bytesDownloaded ?: 0L,
                            totalBytes = progress?.totalBytes,
                            bytesPerSecond = speed,
                            etaSeconds = eta,
                            errorText = row.error?.let { UiText.DynamicString(it) },
                        )
                }
            val visible = states.keys
            rates.keys.removeAll { it.first !in visible }
            _state.update {
                it.copy(
                    queueEntries = rows,
                    episodeDownloads = states,
                    downloadedEpisodeIds = completed,
                )
            }
        }

    lateinit var seasonId: UUID

    fun loadSeason(seasonId: UUID, localOnly: Boolean = useLocalData) {
        useLocalData = localOnly
        this.seasonId = seasonId
        viewModelScope.launch {
            try {
                val season = itemRepository.getSeason(seasonId)
                val episodes =
                    itemRepository.getEpisodes(
                        seriesId = season.seriesId,
                        seasonId = seasonId,
                        fields = listOf(ItemFields.OVERVIEW),
                    )
                _state.emit(_state.value.copy(season = season, episodes = episodes))
            } catch (e: Exception) {
                _state.emit(_state.value.copy(error = e))
            }
        }
    }

    fun onAction(action: SeasonAction) {
        when (action) {
            is SeasonAction.DownloadSeason -> {
                if (_state.value.isQueuing) return
                viewModelScope.launch {
                    _state.value = _state.value.copy(isQueuing = true, queueError = null)
                    try {
                        queue.enqueue(_state.value.episodes, action.storageIndex)
                        refreshDownloads()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _state.value = _state.value.copy(queueError = e.localizedMessage)
                    } finally {
                        _state.value = _state.value.copy(isQueuing = false)
                    }
                }
            }
            is SeasonAction.CancelDownloads -> {
                viewModelScope.launch { queue.cancelSeason(seasonId) }
            }
            is SeasonAction.RetryFailedDownloads -> {
                viewModelScope.launch {
                    queue
                        .entries()
                        .filter { it.seasonId == seasonId && it.state == DownloadQueueEntry.FAILED }
                        .forEach { queue.retry(it.itemId) }
                }
            }
            is SeasonAction.MarkAsPlayed -> {
                viewModelScope.launch {
                    itemRepository.markAsPlayed(seasonId)
                    loadSeason(seasonId)
                }
            }
            is SeasonAction.UnmarkAsPlayed -> {
                viewModelScope.launch {
                    itemRepository.markAsUnplayed(seasonId)
                    loadSeason(seasonId)
                }
            }
            is SeasonAction.MarkAsFavorite -> {
                viewModelScope.launch {
                    itemRepository.markAsFavorite(seasonId)
                    loadSeason(seasonId)
                }
            }
            is SeasonAction.UnmarkAsFavorite -> {
                viewModelScope.launch {
                    itemRepository.unmarkAsFavorite(seasonId)
                    loadSeason(seasonId)
                }
            }
            else -> Unit
        }
    }
}
