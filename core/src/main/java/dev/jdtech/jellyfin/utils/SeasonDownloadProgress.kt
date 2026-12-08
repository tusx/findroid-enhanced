package dev.jdtech.jellyfin.utils

import java.util.UUID

data class SeasonDownloadProgress(val completed: Int, val total: Int, val fraction: Float)

fun summarizeSeasonDownloads(
    episodeIds: Collection<UUID>,
    completedIds: Set<UUID>,
    fractions: Map<UUID, Float>,
): SeasonDownloadProgress {
    val ids = episodeIds.toSet()
    val completed = ids.count { it in completedIds }
    val partial =
        ids.filter { it !in completedIds }
            .sumOf {
                val value = fractions[it] ?: 0f
                if (value.isFinite()) value.coerceIn(0f, 1f).toDouble() else 0.0
            }
    val fraction = if (ids.isEmpty()) 0f else ((completed + partial) / ids.size).toFloat()
    return SeasonDownloadProgress(completed, ids.size, fraction.coerceIn(0f, 1f))
}
