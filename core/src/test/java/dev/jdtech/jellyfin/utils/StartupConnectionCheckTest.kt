package dev.jdtech.jellyfin.utils

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class StartupConnectionCheckTest {
    @Test
    fun aRunningAppDoesNotRecheckOrRepromptAfterConnectionLoss() = runBlocking {
        var calls = 0
        var reachable = true
        val check = StartupConnectionCheck {
            calls++
            if (reachable) null else StartupConnectionFailure.SERVER_UNREACHABLE
        }
        assertNull(check.check(true))
        reachable = false
        assertNull(check.check(true))
        assertEquals(1, calls)
    }

    @Test
    fun retryIsExplicitAndCanRecover() = runBlocking {
        var reachable = false
        val check = StartupConnectionCheck {
            if (reachable) null else StartupConnectionFailure.SERVER_UNREACHABLE
        }
        assertEquals(StartupConnectionFailure.SERVER_UNREACHABLE, check.check(true))
        reachable = true
        assertNull(check.check(true, retry = true))
    }

    @Test
    fun manualOfflineAndNoSavedLoginSkipTheProbeForThatLaunch() = runBlocking {
        var calls = 0
        val check = StartupConnectionCheck {
            calls++
            StartupConnectionFailure.NO_NETWORK
        }
        assertNull(check.check(false))
        assertNull(check.check(true))
        assertEquals(0, calls)
    }

    @Test
    fun noNetworkProducesAnOfferInsteadOfChangingAnyPreference() = runBlocking {
        val check = StartupConnectionCheck { StartupConnectionFailure.NO_NETWORK }
        assertEquals(StartupConnectionFailure.NO_NETWORK, check.check(true))
        assertTrue(check.handledLaunch)
    }

    @Test
    fun cancellationIsNotReportedAsAConnectionFailure() = runBlocking {
        val check = StartupConnectionCheck { throw CancellationException("activity ended") }
        try {
            check.check(true)
            fail("Expected cancellation")
        } catch (_: CancellationException) {
            assertFalse(check.handledLaunch)
        }
    }
}
