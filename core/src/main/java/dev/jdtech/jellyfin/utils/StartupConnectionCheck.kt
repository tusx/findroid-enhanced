package dev.jdtech.jellyfin.utils

import kotlinx.coroutines.CancellationException

enum class StartupConnectionFailure {
    NO_NETWORK,
    SERVER_UNREACHABLE,
}

/** A launch-scoped check, not a monitor: later connection changes cannot raise a prompt. */
class StartupConnectionCheck(private val probe: suspend () -> StartupConnectionFailure?) {
    var handledLaunch: Boolean = false
        private set

    suspend fun check(eligible: Boolean, retry: Boolean = false): StartupConnectionFailure? {
        if (handledLaunch && !retry) return null
        handledLaunch = true
        if (!eligible) return null
        return try {
            probe()
        } catch (e: CancellationException) {
            handledLaunch = false
            throw e
        }
    }
}
