package com.projectp.tvremote

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.projectp.tvremote.crypto.ClientIdentity
import com.projectp.tvremote.data.SettingsStore
import com.projectp.tvremote.data.ShortcutStore
import com.projectp.tvremote.data.TvStore
import com.projectp.tvremote.data.dataStore
import com.projectp.tvremote.discovery.NsdTvDiscovery
import com.projectp.tvremote.discovery.TvDiscovery
import com.projectp.tvremote.monetization.Monetization
import com.projectp.tvremote.monetization.createMonetization
import com.projectp.tvremote.protocol.TlsConnector
import com.projectp.tvremote.protocol.pairing.PairingSession
import com.projectp.tvremote.protocol.remote.RemoteSession
import com.projectp.tvremote.remote.QuickCommandRunner
import com.projectp.tvremote.remote.RemoteController
import com.projectp.tvremote.remote.SessionFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException

/** Manual dependency wiring; one instance per process, owned by [TvRemoteApp]. Cheap to construct on the main thread. */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** filesDir/client.p12, loaded or created on first use; first use must happen off the main thread. */
    private val identityHolder = lazy { loadIdentity() }

    /** The phone's TLS identity, loaded (or created) on Dispatchers.IO. */
    suspend fun identity(): ClientIdentity = withContext(Dispatchers.IO) { identityHolder.value }

    val tvStore = TvStore(appContext.dataStore)
    val shortcutStore = ShortcutStore(appContext.dataStore)
    val settingsStore = SettingsStore(appContext.dataStore)
    val discovery: TvDiscovery = NsdTvDiscovery(appContext)
    val monetization: Monetization = createMonetization(appContext, appScope)

    /** RemoteSession calls its connector on Dispatchers.IO, so resolving the identity here is off the main thread. */
    private val connector = TlsConnector { host, port, timeoutMs ->
        identityHolder.value.connector().connect(host, port, timeoutMs)
    }

    private val sessionFactory = SessionFactory { scope -> RemoteSession(connector, scope) }

    val controller = RemoteController(tvStore, discovery, sessionFactory, appScope, isOnWifi = ::isOnWifi)

    val quickCommands = QuickCommandRunner(tvStore, sessionFactory, appScope)

    init {
        // Warm up: generating a key pair on first launch takes a moment.
        appScope.launch(Dispatchers.IO) { runCatching { identityHolder.value } }
    }

    /** A new pairing attempt presenting this phone's identity; client name is the device model. Call `start`/`finish` on IO. */
    suspend fun newPairingSession(): PairingSession {
        val identity = identity()
        return PairingSession(identity.connector(), identity.certificate, Build.MODEL)
    }

    private fun loadIdentity(): ClientIdentity {
        val file = File(appContext.filesDir, IDENTITY_FILE)
        return try {
            ClientIdentity.loadOrCreate(file)
        } catch (e: Exception) {
            if (!isCorruptIdentity(file, e)) throw e
            // Corrupt keystore: start over with a fresh identity (paired TVs then report NeedsPairing).
            file.delete()
            ClientIdentity.loadOrCreate(file)
        }
    }

    /**
     * True when [error] means the existing identity file is unusable rather than temporarily
     * unreadable: a parse/security failure while the file's bytes can be read right now. Any other
     * failure (e.g. a read error, or no file to load) propagates, so paired TVs are not lost to a
     * transient I/O problem.
     */
    private fun isCorruptIdentity(file: File, error: Exception): Boolean {
        val parseFailure = error is IOException || error is GeneralSecurityException ||
            error is IllegalArgumentException || error is ClassCastException // ASN.1 parsers on some providers
        if (!parseFailure || !file.isFile) return false
        return try {
            file.readBytes()
            true
        } catch (e: IOException) {
            false
        }
    }

    private fun isOnWifi(): Boolean {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private companion object {
        const val IDENTITY_FILE = "client.p12"
    }
}
