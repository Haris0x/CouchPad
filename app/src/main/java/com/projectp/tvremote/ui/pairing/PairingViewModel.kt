package com.projectp.tvremote.ui.pairing

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.projectp.tvremote.TvRemoteApp
import com.projectp.tvremote.crypto.ClientIdentity
import com.projectp.tvremote.discovery.DiscoveredTv
import com.projectp.tvremote.protocol.pairing.PairingError
import com.projectp.tvremote.protocol.pairing.PairingSession
import com.projectp.tvremote.ui.Routes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.security.cert.X509Certificate

sealed interface PairingStep {
    /** Listing discovered TVs (and manual entry). */
    data object Discover : PairingStep

    /** Opening the pairing connection; the TV will show a code. */
    data class Connecting(val target: PairingTarget) : PairingStep

    /** The TV shows a code; [submitting] while it is being checked. */
    data class EnterCode(val target: PairingTarget, val submitting: Boolean = false) : PairingStep
}

/** One-line messages shown in the pairing screen. */
enum class PairingMessage { WrongCode, WrongCodeNewCode, NewCodeShown, CouldNotReach, TvRefused, CouldNotSave }

data class DiscoveryUi(
    val tvs: List<DiscoveredTv> = emptyList(),
    /** Discovery is running. */
    val searching: Boolean = false,
    /** 8 s passed (or discovery stopped) — show tips and manual entry if nothing was found. */
    val tipsDue: Boolean = false,
)

data class PairingUiState(
    val step: PairingStep = PairingStep.Discover,
    val discovery: DiscoveryUi = DiscoveryUi(),
    val message: PairingMessage? = null,
    val manualHostError: Boolean = false,
    /** Pairing finished; the screen should navigate back to the remote. */
    val paired: Boolean = false,
)

/**
 * Discovery → `PairingSession.start` → code entry → `finish` → store and select the TV.
 * Text fields ([code], [manualHost]) are Compose state so typing stays synchronous.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PairingViewModel(app: Application, savedState: SavedStateHandle) : AndroidViewModel(app) {

    private val container = (app as TvRemoteApp).container

    var code by mutableStateOf("")
        private set

    var manualHost by mutableStateOf("")
        private set

    private val form = MutableStateFlow(PairingUiState())

    private val discovery: Flow<DiscoveryUi> = form
        .map { it.step == PairingStep.Discover }
        .distinctUntilChanged()
        .flatMapLatest { discovering -> if (discovering) discoveryFlow() else flowOf(DiscoveryUi()) }

    val state: StateFlow<PairingUiState> = combine(form, discovery) { f, d -> f.copy(discovery = d) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), form.value)

    private var session: PairingSession? = null
    private var job: Job? = null

    init {
        // "Pair again": straight to the code step. Only this target carries the id it replaces, so
        // a TV picked from the list after this attempt fails never deletes the stored one.
        val host: String? = savedState[Routes.ARG_HOST]
        if (host != null) {
            choose(
                PairingTarget.pairAgain(
                    host = host,
                    name = savedState[Routes.ARG_NAME],
                    port = savedState.get<String>(Routes.ARG_PORT)?.toIntOrNull(),
                    replaceId = savedState[Routes.ARG_REPLACE_ID],
                ),
            )
        }
    }

    fun chooseDiscovered(tv: DiscoveredTv) = choose(PairingTarget.discovered(tv))

    fun onManualHostChange(value: String) {
        manualHost = value
        form.update { it.copy(manualHostError = false) }
    }

    fun connectManual() {
        val host = manualHost.trim()
        if (!isValidHost(host)) {
            form.update { it.copy(manualHostError = true) }
            return
        }
        choose(PairingTarget.manual(host))
    }

    fun onCodeChange(value: String) {
        val step = form.value.step
        if (step !is PairingStep.EnterCode || step.submitting) return
        code = normalizePairingCode(value)
        form.update { if (it.message == PairingMessage.WrongCode) it.copy(message = null) else it }
        if (code.length == PAIRING_CODE_LENGTH) submit()
    }

    fun submit() {
        val step = form.value.step
        if (step !is PairingStep.EnterCode || step.submitting || code.length != PAIRING_CODE_LENGTH) return
        val target = step.target
        val enteredCode = code
        form.update { it.copy(step = step.copy(submitting = true), message = null) }
        job = viewModelScope.launch { finishPairing(target, enteredCode) }
    }

    /** Back from the code step: abandon this attempt and return to the list. */
    fun backToDiscovery() {
        abort()
        code = ""
        form.update { it.copy(step = PairingStep.Discover, message = null) }
    }

    override fun onCleared() {
        abort()
    }

    private fun choose(target: PairingTarget) {
        abort()
        code = ""
        form.update { it.copy(step = PairingStep.Connecting(target), message = null, manualHostError = false) }
        job = viewModelScope.launch { startPairing(target, messageWhenShown = null) }
    }

    /** Cancels the running step and closes the socket (off the main thread) so a blocked call returns at once. */
    private fun abort() {
        job?.cancel()
        job = null
        session?.let(::closeInBackground)
        session = null
    }

    /**
     * Closes [s] on IO in the app scope: closing a TLS socket may write and must not run on the
     * main thread, and the close must happen even if this ViewModel is being cleared.
     */
    private fun closeInBackground(s: PairingSession) {
        container.appScope.launch(Dispatchers.IO) { s.close() }
    }

    private suspend fun startPairing(target: PairingTarget, messageWhenShown: PairingMessage?) {
        // Never leave a previous attempt's connection open.
        session?.let(::closeInBackground)
        session = null
        try {
            // A fresh session per attempt: an abandoned attempt may still be unwinding on IO.
            val s = container.newPairingSession().also { session = it }
            blocking(s) { s.start(target.host) }
            form.update { it.copy(step = PairingStep.EnterCode(target), message = messageWhenShown) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = if (e is PairingError.Rejected) PairingMessage.TvRefused else PairingMessage.CouldNotReach
            form.update { it.copy(step = PairingStep.Discover, message = message) }
        }
    }

    /** The TV closed the pairing connection: start again so it shows a new code. */
    private suspend fun restartPairing(target: PairingTarget, message: PairingMessage) {
        code = ""
        form.update { it.copy(step = PairingStep.Connecting(target), message = null) }
        startPairing(target, messageWhenShown = message)
    }

    private suspend fun finishPairing(target: PairingTarget, enteredCode: String) {
        val s = session ?: return restartPairing(target, PairingMessage.NewCodeShown)
        val serverCert: X509Certificate = try {
            blocking(s) { s.finish(enteredCode) }
        } catch (e: PairingError.BadCode) {
            code = ""
            if (s.isOpen) {
                // Caught locally: the TV still shows the same code.
                form.update { it.copy(step = PairingStep.EnterCode(target), message = PairingMessage.WrongCode) }
            } else {
                // The TV rejected the code and closed the connection: get a new code right away.
                restartPairing(target, PairingMessage.WrongCodeNewCode)
            }
            return
        } catch (e: PairingError) {
            restartPairing(target, PairingMessage.NewCodeShown)
            return
        } catch (e: IOException) {
            restartPairing(target, PairingMessage.NewCodeShown)
            return
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Anything else (e.g. a malformed reply the parser rejects): start over with a new code.
            restartPairing(target, PairingMessage.NewCodeShown)
            return
        }
        // Paired: the TV trusts this phone. A failure from here on is a storage problem, not a reset.
        try {
            save(ClientIdentity.fingerprint(serverCert), target)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            code = ""
            form.update { it.copy(step = PairingStep.Discover, message = PairingMessage.CouldNotSave) }
            return
        }
        form.update { it.copy(paired = true) }
    }

    /** Stores the paired TV and selects it; `selectTv` also makes it the last-used TV. */
    private suspend fun save(id: String, target: PairingTarget) {
        val tvStore = container.tvStore
        val result = pairingResult(id, target, tvStore.tvs.first())
        tvStore.upsert(result.tv)
        container.controller.selectTv(id)
        result.removeId?.let { stale ->
            // Remove the replaced entry once the new one is selected, so the controller does not
            // briefly fall back to another TV.
            withTimeoutOrNull(SELECT_WAIT_MS) { tvStore.lastUsedId.first { it == id } }
            tvStore.remove(stale)
        }
    }

    /** Runs a blocking pairing call on IO; if cancelled meanwhile, closes [s] so no socket is left open. */
    private suspend fun <T> blocking(s: PairingSession, call: () -> T): T =
        try {
            withContext(Dispatchers.IO) { call() }
        } catch (e: CancellationException) {
            closeInBackground(s)
            throw e
        }

    /** Discovered TVs, plus a flag once 8 s pass (or discovery stops) so the screen can offer tips. */
    private fun discoveryFlow(): Flow<DiscoveryUi> = channelFlow {
        var tvs = emptyList<DiscoveredTv>()
        var timedOut = false
        var running = true
        suspend fun publish() = send(DiscoveryUi(tvs, searching = running, tipsDue = timedOut || !running))
        publish()
        launch {
            delay(TIPS_AFTER_MS)
            timedOut = true
            publish()
        }
        try {
            container.discovery.discover().collect {
                tvs = it
                publish()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Discovery unavailable: fall through to tips and manual entry.
        }
        running = false
        publish()
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val TIPS_AFTER_MS = 8_000L
        const val SELECT_WAIT_MS = 2_000L
    }
}
