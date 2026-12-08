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

/**
 * DownloadManager publishes byte counts in batches. A rolling window smooths those batches; one
 * unchanged poll is not a stopped transfer. A real stall still reaches zero.
 */
class DownloadRateEstimator(
    private val windowMillis: Long = 5000L,
    private val stalledAfterMillis: Long = 6000L,
) {
    private val samples = java.util.ArrayDeque<Pair<Long, Long>>()
    private var lastChangeMillis: Long? = null
    private var smoothedRate: Double? = null

    fun sample(
        bytes: Long,
        total: Long?,
        elapsedMillis: Long,
        running: Boolean,
    ): Pair<Long?, Long?> {
        val previous = samples.peekLast()
        if (
            !running ||
                previous == null ||
                bytes < previous.second ||
                elapsedMillis <= previous.first
        ) {
            samples.clear()
            smoothedRate = null
            lastChangeMillis = elapsedMillis
            if (running) samples.addLast(elapsedMillis to bytes)
            return null to null
        }
        if (bytes > previous.second) lastChangeMillis = elapsedMillis
        samples.addLast(elapsedMillis to bytes)
        while (samples.size > 2 && samples.elementAt(1).first <= elapsedMillis - windowMillis) {
            samples.removeFirst()
        }
        if (elapsedMillis - (lastChangeMillis ?: elapsedMillis) >= stalledAfterMillis) {
            smoothedRate = null
            return 0L to null
        }
        val first = samples.peekFirst() ?: return null to null
        val elapsed = elapsedMillis - first.first
        val delta = bytes - first.second
        if (delta > 0L && elapsed > 0L) {
            val rate = delta.toDouble() * 1000 / elapsed
            smoothedRate = smoothedRate?.let { it * 0.7 + rate * 0.3 } ?: rate
        }
        val average = smoothedRate ?: return null to null
        val remaining =
            total
                ?.takeIf { it > 0L }
                ?.let {
                    kotlin.math.ceil((it - bytes).coerceAtLeast(0).toDouble() / average).toLong()
                }
        return average.toLong() to remaining
    }
}
