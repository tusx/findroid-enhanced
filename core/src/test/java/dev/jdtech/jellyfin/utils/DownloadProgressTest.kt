package dev.jdtech.jellyfin.utils

import android.app.DownloadManager
import org.junit.Assert.*
import org.junit.Test

class DownloadProgressTest {
    @Test
    fun sizesBeyondTwoGigabytesKeepTheirPercentage() {
        val progress =
            DownloadProgress(DownloadManager.STATUS_RUNNING, 5_000_000_000L, 10_000_000_000L)
        assertEquals(0.5f, progress.fraction!!, 0.0001f)
    }

    @Test
    fun unknownLengthHasNoPercentageOrEta() {
        assertNull(DownloadProgress(DownloadManager.STATUS_RUNNING, 1024L).fraction)
        val rate = DownloadRateEstimator()
        rate.sample(0, null, 1000, true)
        val (speed, eta) = rate.sample(1024, null, 2000, true)
        assertEquals(1024L, speed)
        assertNull(eta)
    }

    @Test
    fun percentageIsBoundedEvenForAnIncorrectServerLength() {
        assertEquals(1f, DownloadProgress(DownloadManager.STATUS_RUNNING, 101, 100).fraction!!, 0f)
        assertEquals(0f, DownloadProgress(DownloadManager.STATUS_RUNNING, -1, 100).fraction!!, 0f)
    }

    @Test
    fun firstSampleDoesNotInventASpeed() {
        assertEquals(null to null, DownloadRateEstimator().sample(500, 1000, 5000, true))
    }

    @Test
    fun knownLengthGivesAnEstimatedRemainingTime() {
        val estimator = DownloadRateEstimator()
        estimator.sample(0, 10000, 1000, true)
        val (speed, eta) = estimator.sample(1000, 10000, 2000, true)
        assertEquals(1000L, speed)
        assertEquals(9L, eta)
    }

    @Test
    fun batchedByteUpdatesDoNotAlternateBetweenSpeedAndZero() {
        val estimator = DownloadRateEstimator()
        estimator.sample(0, 10000, 1000, true)
        assertTrue(estimator.sample(1000, 10000, 2000, true).first!! > 0L)
        assertTrue(estimator.sample(1000, 10000, 3000, true).first!! > 0L)
        assertTrue(estimator.sample(2000, 10000, 4000, true).first!! > 0L)
        assertTrue(estimator.sample(2000, 10000, 5000, true).first!! > 0L)
    }

    @Test
    fun aSustainedStallEventuallyShowsZeroAndNoEta() {
        val estimator = DownloadRateEstimator()
        estimator.sample(0, 10000, 1000, true)
        estimator.sample(1000, 10000, 2000, true)
        assertTrue(estimator.sample(1000, 10000, 3000, true).first!! > 0L)
        assertEquals(0L to null, estimator.sample(1000, 10000, 8000, true))
    }

    @Test
    fun pausingClearsTheSpeedImmediatelyAndResumeStartsFresh() {
        val estimator = DownloadRateEstimator()
        estimator.sample(0, 10000, 1000, true)
        estimator.sample(1000, 10000, 2000, true)
        assertEquals(null to null, estimator.sample(1000, 10000, 3000, false))
        assertEquals(null to null, estimator.sample(1000, 10000, 4000, true))
        assertEquals(1000L, estimator.sample(2000, 10000, 5000, true).first)
    }

    @Test
    fun restartAndClockResetDiscardOldSamples() {
        val estimator = DownloadRateEstimator()
        estimator.sample(2000, 10000, 2000, true)
        assertEquals(null to null, estimator.sample(0, 10000, 3000, true))
        assertEquals(null to null, estimator.sample(100, 10000, 1000, true))
    }
}
