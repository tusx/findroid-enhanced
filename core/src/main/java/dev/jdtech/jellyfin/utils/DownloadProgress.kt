package dev.jdtech.jellyfin.utils

import android.app.DownloadManager

data class DownloadProgress(
    val status: Int = -1,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long? = null,
    val reason: Int? = null,
) {
    val fraction: Float?
        get() =
            when {
                status == DownloadManager.STATUS_SUCCESSFUL -> 1f
                totalBytes != null && totalBytes > 0L ->
                    (bytesDownloaded.toDouble() / totalBytes).coerceIn(0.0, 1.0).toFloat()
                else -> null
            }
}

/** Samples monotonic time, never inventing an ETA for an unknown size or stopped transfer. */
class DownloadRateEstimator {
    private var previousBytes: Long? = null
    private var previousTime: Long? = null
    private var smoothedRate: Double? = null

    fun sample(
        bytes: Long,
        total: Long?,
        elapsedMillis: Long,
        running: Boolean,
    ): Pair<Long?, Long?> {
        val lastBytes = previousBytes
        val lastTime = previousTime
        previousBytes = bytes
        previousTime = elapsedMillis
        if (
            !running ||
                lastBytes == null ||
                lastTime == null ||
                bytes < lastBytes ||
                elapsedMillis <= lastTime
        ) {
            smoothedRate = null
            return null to null
        }
        val rate = (bytes - lastBytes).toDouble() * 1000 / (elapsedMillis - lastTime)
        if (rate == 0.0) {
            smoothedRate = null
            return 0L to null
        }
        val average = smoothedRate?.let { it * 0.7 + rate * 0.3 } ?: rate
        smoothedRate = average
        val remaining =
            total
                ?.takeIf { it > 0L }
                ?.let {
                    kotlin.math.ceil((it - bytes).coerceAtLeast(0).toDouble() / average).toLong()
                }
        return average.toLong() to remaining
    }
}
