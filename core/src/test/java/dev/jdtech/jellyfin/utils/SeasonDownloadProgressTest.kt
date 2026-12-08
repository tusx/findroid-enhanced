package dev.jdtech.jellyfin.utils

import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class SeasonDownloadProgressTest {
    private val a = UUID(0, 1)
    private val b = UUID(0, 2)
    private val otherSeason = UUID(0, 3)

    @Test
    fun completedEpisodesAndCurrentPartialFileContributeOnce() {
        val summary = summarizeSeasonDownloads(listOf(a, b), setOf(a), mapOf(a to 1f, b to 0.5f))
        assertEquals(1, summary.completed)
        assertEquals(2, summary.total)
        assertEquals(0.75f, summary.fraction, 0.0001f)
    }

    @Test
    fun duplicatesAndOtherSeasonsCannotInflateProgress() {
        val summary =
            summarizeSeasonDownloads(listOf(a, a, b), setOf(otherSeason), mapOf(otherSeason to 1f))
        assertEquals(2, summary.total)
        assertEquals(0, summary.completed)
        assertEquals(0f, summary.fraction, 0f)
    }

    @Test
    fun emptySeasonsDoNotProduceNaN() {
        assertEquals(0f, summarizeSeasonDownloads(emptyList(), emptySet(), emptyMap()).fraction, 0f)
    }

    @Test
    fun badProgressSamplesAreBounded() {
        assertEquals(
            0.5f,
            summarizeSeasonDownloads(listOf(a, b), emptySet(), mapOf(a to 2f, b to Float.NaN))
                .fraction,
            0f,
        )
    }
}
