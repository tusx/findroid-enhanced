package dev.jdtech.jellyfin.film.presentation.downloads

import android.app.DownloadManager
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jdtech.jellyfin.core.Constants
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.core.presentation.downloader.DownloaderState
import dev.jdtech.jellyfin.database.ServerDatabaseDao
import dev.jdtech.jellyfin.film.presentation.collection.CollectionState
import dev.jdtech.jellyfin.models.CollectionSection
import dev.jdtech.jellyfin.models.DownloadQueueEntry
import dev.jdtech.jellyfin.models.FindroidMovie
import dev.jdtech.jellyfin.models.FindroidShow
import dev.jdtech.jellyfin.models.UiText
import dev.jdtech.jellyfin.repository.JellyfinRepository
import dev.jdtech.jellyfin.settings.domain.AppPreferences
import dev.jdtech.jellyfin.utils.DownloadQueue
import dev.jdtech.jellyfin.utils.DownloadRateEstimator
import dev.jdtech.jellyfin.utils.DownloadTransfer
import dev.jdtech.jellyfin.utils.Downloader
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class DownloadsViewModel
@Inject
constructor(
    private val repository: JellyfinRepository,
    private val queue: DownloadQueue,
    private val downloader: Downloader,
    private val database: ServerDatabaseDao,
    private val preferences: AppPreferences,
) : ViewModel() {
    private val _state = MutableStateFlow(CollectionState())
    val state = _state.asStateFlow()

    private val _transfers = MutableStateFlow<List<DownloadTransfer>>(emptyList())
    val transfers = _transfers.asStateFlow()
    private var polling: Job? = null
    private var observingTransfers = false

    fun cancelTransfer(itemId: UUID) {
        viewModelScope.launch { queue.cancelById(itemId) }
    }

    fun retryTransfer(itemId: UUID) {
        viewModelScope.launch { queue.retry(itemId) }
    }

    private fun observeTransfers() {
        if (observingTransfers) return
        observingTransfers = true
        polling = viewModelScope.launch {
            val rates = mutableMapOf<UUID, DownloadRateEstimator>()
            var lastCompleted = -1
            while (true) {
                try {
                    val entries = queue.entries()
                    val rows = entries.filter {
                        it.state in
                            listOf(
                                DownloadQueueEntry.QUEUED,
                                DownloadQueueEntry.RUNNING,
                                DownloadQueueEntry.FAILED,
                            )
                    }
                    val transfers = rows.map { row ->
                        val id =
                            row.downloadId
                                ?: database
                                    .getSources(row.itemId)
                                    .firstOrNull { it.path.endsWith(".download") }
                                    ?.downloadId
                        val progress = id?.let { downloader.getProgress(it) }
                        val (speed, eta) =
                            rates
                                .getOrPut(row.itemId) { DownloadRateEstimator() }
                                .sample(
                                    progress?.bytesDownloaded ?: 0L,
                                    progress?.totalBytes,
                                    SystemClock.elapsedRealtime(),
                                    progress?.status == DownloadManager.STATUS_RUNNING,
                                )
                        val status =
                            when {
                                row.state == DownloadQueueEntry.FAILED ->
                                    DownloadManager.STATUS_FAILED
                                progress != null -> progress.status
                                else -> DownloadManager.STATUS_PENDING
                            }
                        DownloadTransfer(
                            row.itemId,
                            row.title,
                            DownloaderState(
                                status = status,
                                progress = progress?.fraction ?: 0f,
                                progressKnown = progress?.fraction != null,
                                bytesDownloaded = progress?.bytesDownloaded ?: 0L,
                                totalBytes = progress?.totalBytes,
                                bytesPerSecond = speed,
                                etaSeconds = eta,
                                errorText = row.error?.let { UiText.DynamicString(it) },
                            ),
                        )
                    }
                    rates.keys.retainAll(rows.map { it.itemId }.toSet())
                    _transfers.value = transfers
                    val completed = entries.count { it.state == DownloadQueueEntry.COMPLETED }
                    if (lastCompleted != completed) {
                        lastCompleted = completed
                        loadItems()
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // The library view still exposes its load error and can be retried.
                }
                delay(1000)
            }
        }
    }

    fun loadItems() {
        observeTransfers()
        viewModelScope.launch {
            _state.emit(_state.value.copy(isLoading = true, error = null))

            try {
                val items = repository.getDownloads()

                val sections = mutableListOf<CollectionSection>()

                withContext(Dispatchers.Default) {
                    CollectionSection(
                            Constants.FAVORITE_TYPE_MOVIES,
                            UiText.StringResource(CoreR.string.movies_label),
                            items.filterIsInstance<FindroidMovie>(),
                        )
                        .let {
                            if (it.items.isNotEmpty()) {
                                sections.add(it)
                            }
                        }
                    CollectionSection(
                            Constants.FAVORITE_TYPE_SHOWS,
                            UiText.StringResource(CoreR.string.shows_label),
                            items.filterIsInstance<FindroidShow>(),
                        )
                        .let {
                            if (it.items.isNotEmpty()) {
                                sections.add(it)
                            }
                        }
                }

                _state.emit(_state.value.copy(isLoading = false, sections = sections))
            } catch (e: Exception) {
                _state.emit(_state.value.copy(isLoading = false, error = e))
            }
        }
    }
}
