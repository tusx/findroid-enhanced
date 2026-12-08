package dev.jdtech.jellyfin.utils

import dev.jdtech.jellyfin.core.presentation.downloader.DownloaderState
import java.util.UUID

data class DownloadTransfer(val itemId: UUID, val title: String, val state: DownloaderState)
