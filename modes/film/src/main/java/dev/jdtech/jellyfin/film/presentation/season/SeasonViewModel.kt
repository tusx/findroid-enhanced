package dev.jdtech.jellyfin.film.presentation.season

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jdtech.jellyfin.models.DownloadQueueEntry
import dev.jdtech.jellyfin.repository.JellyfinRepository
import dev.jdtech.jellyfin.repository.JellyfinRepositoryOfflineImpl
import dev.jdtech.jellyfin.utils.DownloadQueue
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.ItemFields

@HiltViewModel
class SeasonViewModel
@Inject
constructor(
    private val repository: JellyfinRepository,
    private val offlineRepository: JellyfinRepositoryOfflineImpl,
    private val queue: DownloadQueue,
) : ViewModel() {
    private var useLocalData = false
    private val itemRepository: JellyfinRepository
        get() = if (useLocalData) offlineRepository else repository

    private val _state = MutableStateFlow(SeasonState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            while (true) {
                if (::seasonId.isInitialized) {
                    _state.value =
                        _state.value.copy(
                            queueEntries = queue.entries().filter { it.seasonId == seasonId },
                        )
                }
                delay(1000)
            }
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
