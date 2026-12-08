package dev.jdtech.jellyfin.core.presentation.downloader

import android.app.DownloadManager
import dev.jdtech.jellyfin.models.UiText

data class DownloaderState(
    val status: Int = 0,
    val progress: Float = 0f,
    val errorText: UiText? = null,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long? = null,
    val bytesPerSecond: Long? = null,
    val etaSeconds: Long? = null,
    val progressKnown: Boolean = false,
) {
    val isActive: Boolean
        get() =
            status in
                arrayOf(
                    DownloadManager.STATUS_PENDING,
                    DownloadManager.STATUS_RUNNING,
                    DownloadManager.STATUS_PAUSED,
                )

    // Retain failed cards so the retry action and failure message remain available.
    val isDownloading: Boolean
        get() = isActive || status == DownloadManager.STATUS_FAILED
}
