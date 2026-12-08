package dev.jdtech.jellyfin.core.presentation.downloader

import android.app.Application
import android.app.DownloadManager
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jdtech.jellyfin.database.ServerDatabaseDao
import dev.jdtech.jellyfin.models.DownloadQueueEntry
import dev.jdtech.jellyfin.models.FindroidItem
import dev.jdtech.jellyfin.models.FindroidSourceType
import dev.jdtech.jellyfin.models.UiText
import dev.jdtech.jellyfin.models.isDownloading
import dev.jdtech.jellyfin.utils.DownloadQueue
import dev.jdtech.jellyfin.utils.DownloadRateEstimator
import dev.jdtech.jellyfin.utils.Downloader
import dev.jdtech.jellyfin.utils.finalizeDownload
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

@HiltViewModel
class DownloaderViewModel
@Inject
constructor(
    private val downloader: Downloader,
    private val queue: DownloadQueue,
    private val application: Application,
    private val database: ServerDatabaseDao,
) : ViewModel() {
    private val _state = MutableStateFlow(DownloaderState())
    val state = _state.asStateFlow()
    private val eventsChannel = Channel<DownloaderEvent>(Channel.BUFFERED)
    val events = eventsChannel.receiveAsFlow()
    private var polling: Job? = null
    private var actionJob: Job? = null
    var downloadId: Long? = null

    fun update(item: FindroidItem) {
        viewModelScope.launch {
            val row = queue.entry(item.id)
            if (
                item.isDownloading() ||
                    row?.state in
                        listOf(
                            DownloadQueueEntry.QUEUED,
                            DownloadQueueEntry.RUNNING,
                            DownloadQueueEntry.FAILED,
                        )
            ) {
                poll(item)
            } else {
                polling?.cancel()
                _state.value = DownloaderState()
            }
        }
    }

    private fun download(item: FindroidItem, storageIndex: Int) {
        if (actionJob?.isActive == true) return
        actionJob = viewModelScope.launch {
            _state.value = DownloaderState(status = DownloadManager.STATUS_PENDING)
            try {
                queue.enqueue(listOf(item), storageIndex)
                poll(item)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value =
                    DownloaderState(
                        status = DownloadManager.STATUS_FAILED,
                        errorText =
                            UiText.DynamicString(e.localizedMessage ?: "Could not queue download"),
                    )
            }
        }
    }

    private fun poll(item: FindroidItem) {
        polling?.cancel()
        polling = viewModelScope.launch {
            val rate = DownloadRateEstimator()
            while (true) {
                val row = queue.entry(item.id)
                if (row?.state == DownloadQueueEntry.CANCELLED) {
                    _state.value = DownloaderState()
                    break
                }
                downloadId =
                    row?.downloadId
                        ?: database
                            .getSources(item.id)
                            .firstOrNull { it.path.endsWith(".download") }
                            ?.downloadId
                if (row?.state == DownloadQueueEntry.COMPLETED) {
                    _state.value =
                        DownloaderState(
                            status = DownloadManager.STATUS_SUCCESSFUL,
                            progress = 1f,
                            progressKnown = true,
                        )
                    eventsChannel.send(DownloaderEvent.Successful)
                    break
                }
                if (row?.state == DownloadQueueEntry.FAILED) {
                    _state.value =
                        DownloaderState(
                            status = DownloadManager.STATUS_FAILED,
                            errorText = row.error?.let { UiText.DynamicString(it) },
                        )
                    break
                }
                if (downloadId == null) {
                    _state.value =
                        DownloaderState(
                            status = DownloadManager.STATUS_PENDING,
                            errorText = row?.error?.let { UiText.DynamicString(it) },
                        )
                } else {
                    val progress = downloader.getProgress(downloadId)
                    val (speed, eta) =
                        rate.sample(
                            progress.bytesDownloaded,
                            progress.totalBytes,
                            SystemClock.elapsedRealtime(),
                            progress.status == DownloadManager.STATUS_RUNNING,
                        )
                    _state.value =
                        DownloaderState(
                            status = progress.status,
                            progress = progress.fraction ?: 0f,
                            progressKnown = progress.fraction != null,
                            bytesDownloaded = progress.bytesDownloaded,
                            totalBytes = progress.totalBytes,
                            bytesPerSecond = speed,
                            etaSeconds = eta,
                            errorText =
                                if (progress.status == DownloadManager.STATUS_FAILED)
                                    UiText.DynamicString(
                                        "Download failed (code " + progress.reason + ")",
                                    )
                                else null,
                        )
                    if (progress.status == DownloadManager.STATUS_SUCCESSFUL) {
                        if (finalizeDownload(application, database, downloadId!!)) {
                            eventsChannel.send(DownloaderEvent.Successful)
                            break
                        }
                    }
                    if (progress.status == DownloadManager.STATUS_FAILED) break
                }
                delay(1000)
            }
        }
    }

    private fun cancelDownload(item: FindroidItem) {
        viewModelScope.launch {
            polling?.cancel()
            if (queue.entry(item.id) != null) queue.cancel(item)
            else downloadId?.let { downloader.cancelDownload(item, it) }
            _state.value = DownloaderState()
        }
    }

    private fun deleteDownload(item: FindroidItem) {
        viewModelScope.launch {
            val source =
                item.sources.firstOrNull { it.type == FindroidSourceType.LOCAL } ?: return@launch
            downloader.deleteItem(item, source)
            eventsChannel.send(DownloaderEvent.Deleted)
        }
    }

    fun onAction(action: DownloaderAction) {
        when (action) {
            is DownloaderAction.Download -> download(action.item, action.storageIndex)
            is DownloaderAction.DeleteDownload -> deleteDownload(action.item)
            is DownloaderAction.CancelDownload -> cancelDownload(action.item)
        }
    }
}
