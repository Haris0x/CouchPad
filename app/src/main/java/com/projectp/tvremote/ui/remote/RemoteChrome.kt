package com.projectp.tvremote.ui.remote

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.projectp.tvremote.R
import com.projectp.tvremote.data.PairedTv
import com.projectp.tvremote.protocol.remote.KeyCodes
import com.projectp.tvremote.protocol.remote.KeyDirection
import com.projectp.tvremote.remote.ConnectionState

/** Status label and dot colour for the top bar. */
@Composable
private fun statusOf(connection: ConnectionState): Pair<String, Color>? {
    val colors = MaterialTheme.colorScheme
    return when (connection) {
        is ConnectionState.Connected -> stringResource(R.string.status_connected) to colors.primary
        is ConnectionState.Connecting -> stringResource(R.string.status_connecting) to colors.tertiary
        is ConnectionState.Reconnecting -> stringResource(R.string.status_reconnecting) to colors.tertiary
        is ConnectionState.NeedsPairing -> stringResource(R.string.status_needs_pairing) to colors.error
        ConnectionState.NoWifi -> stringResource(R.string.status_no_wifi) to colors.error
        ConnectionState.NoTv -> null
    }
}

/**
 * Top bar: TV name (tap → switcher) with a status line, power (set apart at the top, away from
 * the thumb, in the error colour), and an overflow menu with Shortcuts and Settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteTopBar(
    state: RemoteUiState,
    onOpenSwitcher: () -> Unit,
    onPower: (Int, KeyDirection) -> Unit,
    onOpenShortcuts: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val hasTvs = !state.tvs.isNullOrEmpty()
    TopAppBar(
        title = {
            if (hasTvs) {
                val switchLabel = stringResource(R.string.switch_tv)
                Column(
                    Modifier
                        .clickable(role = Role.Button, onClickLabel = switchLabel, onClick = onOpenSwitcher)
                        .padding(vertical = 4.dp, horizontal = 4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            state.currentTv?.name ?: stringResource(R.string.choose_tv),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                    }
                    statusOf(state.connection)?.let { (label, color) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(color, CircleShape))
                            Text(
                                label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                }
            } else {
                Text(stringResource(R.string.app_name))
            }
        },
        actions = {
            if (state.currentTv != null) {
                FilledIconButton(
                    onClick = { onPower(KeyCodes.POWER, KeyDirection.SHORT) },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                    // 56 dp like the other primary keys; fits the 64 dp bar with 4 dp to spare.
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(
                        Icons.Filled.PowerSettingsNew,
                        contentDescription = stringResource(R.string.power),
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            OverflowMenu(onOpenShortcuts, onOpenSettings)
        },
    )
}

@Composable
private fun OverflowMenu(onOpenShortcuts: () -> Unit, onOpenSettings: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_shortcuts)) },
                onClick = {
                    open = false
                    onOpenShortcuts()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_settings)) },
                onClick = {
                    open = false
                    onOpenSettings()
                },
            )
        }
    }
}

/** "Pair again" when the TV no longer trusts us; "connect to Wi-Fi" when the phone is off Wi-Fi. */
@Composable
fun StatusBanner(connection: ConnectionState, onPairAgain: (PairedTv) -> Unit) {
    when (connection) {
        is ConnectionState.NeedsPairing -> Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            ) {
                Text(stringResource(R.string.needs_pairing_message), modifier = Modifier.weight(1f))
                Button(onClick = { onPairAgain(connection.tv) }) { Text(stringResource(R.string.pair_again)) }
            }
        }
        ConnectionState.NoWifi -> Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(16.dp),
            ) {
                Icon(Icons.Filled.WifiOff, contentDescription = null)
                Text(stringResource(R.string.no_wifi_message))
            }
        }
        else -> Unit
    }
}

/** No paired TV: explain and offer "Find my TV". */
@Composable
fun EmptyState(onFindTv: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
    ) {
        Icon(
            Icons.Filled.Tv,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(72.dp),
        )
        Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            stringResource(R.string.empty_body),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(max = 360.dp),
        )
        Button(onClick = onFindTv, modifier = Modifier.padding(top = 8.dp).size(width = 220.dp, height = 56.dp)) {
            Text(stringResource(R.string.find_my_tv))
        }
    }
}
