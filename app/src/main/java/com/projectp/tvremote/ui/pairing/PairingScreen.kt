package com.projectp.tvremote.ui.pairing

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.projectp.tvremote.R
import com.projectp.tvremote.discovery.DiscoveredTv
import com.projectp.tvremote.ui.theme.TvRemoteTheme

/** Callbacks of the stateless [PairingScreen]. */
data class PairingCallbacks(
    val onChooseTv: (DiscoveredTv) -> Unit = {},
    val onManualHostChange: (String) -> Unit = {},
    val onConnectManual: () -> Unit = {},
    val onCodeChange: (String) -> Unit = {},
    val onSubmitCode: () -> Unit = {},
    val onBack: () -> Unit = {},
)

/** Stateful pairing screen; [onPaired] runs once the TV is stored and selected. */
@Composable
fun PairingRoute(onPaired: () -> Unit, onBack: () -> Unit, viewModel: PairingViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val latestOnPaired by rememberUpdatedState(onPaired)
    LaunchedEffect(state.paired) { if (state.paired) latestOnPaired() }

    val inFlow = state.step != PairingStep.Discover
    BackHandler(enabled = inFlow) { viewModel.backToDiscovery() }

    PairingScreen(
        state = state,
        code = viewModel.code,
        manualHost = viewModel.manualHost,
        callbacks = PairingCallbacks(
            onChooseTv = viewModel::chooseDiscovered,
            onManualHostChange = viewModel::onManualHostChange,
            onConnectManual = viewModel::connectManual,
            onCodeChange = viewModel::onCodeChange,
            onSubmitCode = viewModel::submit,
            onBack = { if (inFlow) viewModel.backToDiscovery() else onBack() },
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairingScreen(
    state: PairingUiState,
    code: String,
    manualHost: String,
    callbacks: PairingCallbacks,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pairing_title)) },
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .padding(padding)
                .imePadding()
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            state.message?.let { MessageCard(it) }
            when (val step = state.step) {
                PairingStep.Discover -> DiscoverStep(state, manualHost, callbacks)
                is PairingStep.Connecting -> ConnectingStep(step.target.name)
                is PairingStep.EnterCode -> CodeStep(step, code, callbacks)
            }
        }
    }
}

@Composable
private fun MessageCard(message: PairingMessage) {
    val text = when (message) {
        PairingMessage.WrongCode -> R.string.pairing_wrong_code
        PairingMessage.WrongCodeNewCode -> R.string.pairing_wrong_code_new_code
        PairingMessage.NewCodeShown -> R.string.pairing_new_code
        PairingMessage.CouldNotReach -> R.string.pairing_could_not_reach
        PairingMessage.TvRefused -> R.string.pairing_refused
        PairingMessage.CouldNotSave -> R.string.pairing_could_not_save
    }
    val isError = message != PairingMessage.NewCodeShown
    Card(
        colors = if (isError) {
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            )
        } else {
            CardDefaults.cardColors()
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(text), modifier = Modifier.padding(16.dp))
    }
}

@Composable
private fun DiscoverStep(state: PairingUiState, manualHost: String, callbacks: PairingCallbacks) {
    val discovery = state.discovery
    val nothingFound = discovery.tvs.isEmpty()
    var manualOpen by rememberSaveable { mutableStateOf(false) }
    val showManual = manualOpen || (nothingFound && discovery.tipsDue) || state.manualHostError

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (discovery.searching) CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
        Text(
            stringResource(if (nothingFound) R.string.pairing_searching else R.string.pairing_found),
            style = MaterialTheme.typography.titleMedium,
        )
    }

    discovery.tvs.forEach { tv ->
        Card(Modifier.fillMaxWidth()) {
            ListItem(
                headlineContent = { Text(tv.name) },
                supportingContent = { Text(tv.host) },
                leadingContent = { Icon(Icons.Filled.Tv, contentDescription = null) },
                modifier = Modifier.clickable(role = Role.Button) { callbacks.onChooseTv(tv) },
            )
        }
    }

    if (nothingFound && discovery.tipsDue) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.pairing_tips_title), style = MaterialTheme.typography.titleSmall)
                BulletItem(stringResource(R.string.pairing_tip_same_wifi))
                BulletItem(stringResource(R.string.pairing_tip_isolation))
                BulletItem(stringResource(R.string.pairing_tip_ip))
            }
        }
    }

    if (showManual) {
        OutlinedTextField(
            value = manualHost,
            onValueChange = callbacks.onManualHostChange,
            label = { Text(stringResource(R.string.pairing_ip_label)) },
            supportingText = {
                Text(stringResource(if (state.manualHostError) R.string.pairing_ip_invalid else R.string.pairing_ip_example))
            },
            isError = state.manualHostError,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { callbacks.onConnectManual() }),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = callbacks.onConnectManual, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.pairing_connect))
        }
    } else {
        TextButton(onClick = { manualOpen = true }) { Text(stringResource(R.string.pairing_enter_ip)) }
    }
}

/** One list item with a hanging bullet, so wrapped lines align with the text, not the bullet. */
@Composable
private fun BulletItem(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.list_bullet), modifier = Modifier.clearAndSetSemantics {})
        Text(text, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ConnectingStep(name: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.padding(vertical = 24.dp),
    ) {
        CircularProgressIndicator()
        Text(stringResource(R.string.pairing_connecting, name), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun CodeStep(step: PairingStep.EnterCode, code: String, callbacks: PairingCallbacks) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(step.submitting) { if (!step.submitting) focusRequester.requestFocus() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
    ) {
        Text(
            stringResource(R.string.pairing_code_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.pairing_code_subtitle, step.target.name),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        OutlinedTextField(
            value = code,
            onValueChange = callbacks.onCodeChange,
            enabled = !step.submitting,
            singleLine = true,
            label = { Text(stringResource(R.string.pairing_code_label)) },
            textStyle = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 32.sp,
                letterSpacing = 8.sp,
                textAlign = TextAlign.Center,
            ),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { callbacks.onSubmitCode() }),
            modifier = Modifier
                .widthIn(max = 320.dp)
                .fillMaxWidth()
                .focusRequester(focusRequester),
        )
        if (step.submitting) {
            CircularProgressIndicator()
        } else {
            Button(
                onClick = callbacks.onSubmitCode,
                enabled = code.length == PAIRING_CODE_LENGTH,
                modifier = Modifier.widthIn(min = 160.dp),
            ) { Text(stringResource(R.string.pairing_pair)) }
        }
    }
}

@Preview(name = "Pairing — code step", showSystemUi = true)
@Composable
private fun PairingCodePreview() {
    TvRemoteTheme {
        PairingScreen(
            state = PairingUiState(step = PairingStep.EnterCode(PairingTarget("Living room TV", "192.168.1.20"))),
            code = "A1F",
            manualHost = "",
            callbacks = PairingCallbacks(),
        )
    }
}

@Preview(name = "Pairing — nothing found", showSystemUi = true)
@Composable
private fun PairingTipsPreview() {
    TvRemoteTheme {
        PairingScreen(
            state = PairingUiState(discovery = DiscoveryUi(searching = true, tipsDue = true)),
            code = "",
            manualHost = "",
            callbacks = PairingCallbacks(),
        )
    }
}
