package dev.jdtech.jellyfin.viewmodels

import android.app.Application
import android.net.ConnectivityManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jdtech.jellyfin.api.JellyfinApi
import dev.jdtech.jellyfin.database.ServerDatabaseDao
import dev.jdtech.jellyfin.settings.domain.AppPreferences
import dev.jdtech.jellyfin.utils.StartupConnectionCheck
import dev.jdtech.jellyfin.utils.StartupConnectionFailure
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StartupConnectionState(
    val failure: StartupConnectionFailure? = null,
    val checking: Boolean = false,
)

@HiltViewModel
class StartupConnectionViewModel
@Inject
constructor(
    private val application: Application,
    private val preferences: AppPreferences,
    private val database: ServerDatabaseDao,
) : ViewModel() {
    private val check = StartupConnectionCheck(::probeSavedServer)
    private val _state = MutableStateFlow(StartupConnectionState())
    val state = _state.asStateFlow()
    private var checkJob: Job? = null
    private var dismissedForLaunch = false

    fun checkAtLaunch(hasSavedLogin: Boolean, manualOffline: Boolean, internalRestart: Boolean) {
        if (check.handledLaunch || dismissedForLaunch) return
        runCheck(hasSavedLogin && !manualOffline && !internalRestart)
    }

    fun retry() {
        if (_state.value.checking) return
        runCheck(eligible = true, retry = true)
    }

    private fun runCheck(eligible: Boolean, retry: Boolean = false) {
        checkJob = viewModelScope.launch {
            _state.value = _state.value.copy(checking = eligible)
            try {
                val failure = check.check(eligible, retry)
                _state.value = StartupConnectionState(failure = failure)
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun continueOnline() {
        dismissedForLaunch = true
        checkJob?.cancel()
        _state.value = StartupConnectionState()
    }

    fun useOfflineMode() {
        continueOnline()
        preferences.sharedPreferences
            .edit()
            .putBoolean(preferences.offlineMode.backendName, true)
            .apply()
        _state.value = StartupConnectionState()
    }

    private suspend fun probeSavedServer(): StartupConnectionFailure? =
        withContext(Dispatchers.IO) {
            val network =
                application.getSystemService(ConnectivityManager::class.java).activeNetwork
                    ?: return@withContext StartupConnectionFailure.NO_NETWORK
            // Reachability of the saved server is decisive: LAN Jellyfin may work without WAN
            // Internet.
            val serverId =
                preferences.getValue(preferences.currentServer) ?: return@withContext null
            val user = database.getServerCurrentUser(serverId) ?: return@withContext null
            val address =
                database.getServerCurrentAddress(serverId)
                    ?: return@withContext StartupConnectionFailure.SERVER_UNREACHABLE
            if (user.accessToken.isNullOrBlank()) return@withContext null
            try {
                val api =
                    JellyfinApi(
                            application.applicationContext,
                            requestTimeout = 5000L,
                            connectTimeout = 3000L,
                            socketTimeout = 3000L,
                        )
                        .apply {
                            this.api.update(
                                baseUrl = address.address,
                                accessToken = user.accessToken,
                            )
                            userId = user.id
                        }
                api.userApi.getCurrentUser()
                null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                StartupConnectionFailure.SERVER_UNREACHABLE
            }
        }
}
