package dev.jdtech.jellyfin.presentation.film.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.utils.StartupConnectionFailure
import dev.jdtech.jellyfin.viewmodels.StartupConnectionViewModel

@Composable
fun StartupConnectionPrompt(
    viewModel: StartupConnectionViewModel,
    hasSavedLogin: Boolean,
    manualOffline: Boolean,
    internalRestart: Boolean,
    onOfflineSelected: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        viewModel.checkAtLaunch(hasSavedLogin, manualOffline, internalRestart)
    }
    val failure = state.failure ?: return
    AlertDialog(
        onDismissRequest = viewModel::continueOnline,
        title = { Text(stringResource(CoreR.string.startup_connection_title)) },
        text = {
            Text(
                stringResource(
                    if (failure == StartupConnectionFailure.NO_NETWORK)
                        CoreR.string.startup_connection_no_network
                    else CoreR.string.startup_connection_server,
                ),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    viewModel.useOfflineMode()
                    onOfflineSelected()
                },
            ) {
                Text(stringResource(CoreR.string.startup_use_offline))
            }
        },
        dismissButton = {
            TextButton(onClick = viewModel::retry, enabled = !state.checking) {
                if (state.checking) CircularProgressIndicator()
                else Text(stringResource(CoreR.string.startup_retry))
            }
            TextButton(onClick = viewModel::continueOnline) {
                Text(stringResource(CoreR.string.startup_continue_online))
            }
        },
    )
}
