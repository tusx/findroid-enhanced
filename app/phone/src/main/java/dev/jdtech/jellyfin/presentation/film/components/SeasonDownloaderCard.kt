package dev.jdtech.jellyfin.presentation.film.components

import android.app.DownloadManager
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.core.presentation.downloader.DownloaderState
import dev.jdtech.jellyfin.presentation.theme.spacings
import dev.jdtech.jellyfin.utils.SeasonDownloadProgress
import kotlin.math.roundToInt

@Composable
fun SeasonDownloaderCard(
    progress: SeasonDownloadProgress,
    currentTitle: String?,
    current: DownloaderState?,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    OutlinedCard {
        Column(Modifier.fillMaxWidth().padding(MaterialTheme.spacings.medium)) {
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(CoreR.string.season_download_progress),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (current == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else
                        LinearProgressIndicator(
                            progress = { progress.fraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                }
                IconButton(onClick = onCancel) {
                    Icon(
                        painterResource(CoreR.drawable.ic_x),
                        stringResource(CoreR.string.cancel_download),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(
                    CoreR.string.download_queue_summary,
                    progress.completed,
                    progress.total,
                ),
            )
            if (currentTitle != null)
                Text(currentTitle, style = MaterialTheme.typography.bodyMedium)
            val status =
                when (current?.status) {
                    DownloadManager.STATUS_RUNNING -> CoreR.string.download_downloading
                    DownloadManager.STATUS_PAUSED -> CoreR.string.download_paused
                    DownloadManager.STATUS_FAILED -> CoreR.string.download_failed
                    else -> CoreR.string.download_pending
                }
            Text(stringResource(status), style = MaterialTheme.typography.bodyMedium)
            if (current != null) {
                if (current.progressKnown)
                    Text(
                        stringResource(
                            CoreR.string.current_download_progress,
                            (current.progress * 100).roundToInt(),
                        ),
                    )
                Text(
                    current.totalBytes?.let {
                        stringResource(
                            CoreR.string.download_size_progress,
                            Formatter.formatFileSize(context, current.bytesDownloaded),
                            Formatter.formatFileSize(context, it),
                        )
                    }
                        ?: stringResource(
                            CoreR.string.download_size_unknown,
                            Formatter.formatFileSize(context, current.bytesDownloaded),
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                current.bytesPerSecond?.let {
                    Text(
                        stringResource(
                            CoreR.string.download_speed,
                            Formatter.formatFileSize(context, it),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                current.etaSeconds?.let {
                    Text(
                        stringResource(CoreR.string.download_eta, DateUtils.formatElapsedTime(it)),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                current.errorText?.let {
                    Text(it.asString(), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
