package com.projectp.tvremote.ui

import android.net.Uri
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.projectp.tvremote.data.PairedTv
import com.projectp.tvremote.ui.pairing.PairingRoute
import com.projectp.tvremote.ui.remote.RemoteRoute
import com.projectp.tvremote.ui.settings.SettingsRoute
import com.projectp.tvremote.ui.shortcuts.ShortcutEditorRoute

/** Navigation routes. `pairing` takes optional arguments to go straight to the code step for a known TV. */
object Routes {
    const val REMOTE = "remote"
    const val SHORTCUTS = "shortcuts"
    const val SETTINGS = "settings"

    const val ARG_HOST = "host"
    const val ARG_NAME = "name"
    const val ARG_PORT = "port"
    const val ARG_REPLACE_ID = "replaceId"
    const val PAIRING = "pairing?$ARG_HOST={$ARG_HOST}&$ARG_NAME={$ARG_NAME}&$ARG_PORT={$ARG_PORT}&$ARG_REPLACE_ID={$ARG_REPLACE_ID}"

    /** Pairing, starting with discovery. */
    fun pairing(): String = "pairing"

    /** Pairing straight to the code step for [tv]'s stored host; on success the old entry is replaced. */
    fun pairAgain(tv: PairedTv): String =
        "pairing?$ARG_HOST=${Uri.encode(tv.host)}&$ARG_NAME=${Uri.encode(tv.name)}" +
            "&$ARG_PORT=${tv.port}&$ARG_REPLACE_ID=${Uri.encode(tv.id)}"
}

private const val FADE_MS = 150

/** The app's screens. [onDestinationChange] receives the current route (used for phone volume keys). */
@Composable
fun AppNavHost(onDestinationChange: (String?) -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val latestOnDestinationChange by rememberUpdatedState(onDestinationChange)
    LaunchedEffect(route) { latestOnDestinationChange(route) }

    NavHost(
        navController = nav,
        startDestination = Routes.REMOTE,
        enterTransition = { fadeIn(tween(FADE_MS)) },
        exitTransition = { fadeOut(tween(FADE_MS)) },
    ) {
        composable(Routes.REMOTE) {
            RemoteRoute(
                onPairNewTv = { nav.navigateSingle(Routes.pairing()) },
                onPairAgain = { tv -> nav.navigateSingle(Routes.pairAgain(tv)) },
                onOpenShortcuts = { nav.navigateSingle(Routes.SHORTCUTS) },
                onOpenSettings = { nav.navigateSingle(Routes.SETTINGS) },
            )
        }
        composable(
            Routes.PAIRING,
            arguments = listOf(Routes.ARG_HOST, Routes.ARG_NAME, Routes.ARG_PORT, Routes.ARG_REPLACE_ID).map { name ->
                navArgument(name) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            },
        ) { entry ->
            PairingRoute(
                onPaired = { nav.popBackStack(Routes.REMOTE, inclusive = false) },
                onBack = { nav.popFrom(entry) },
            )
        }
        composable(Routes.SHORTCUTS) { entry -> ShortcutEditorRoute(onBack = { nav.popFrom(entry) }) }
        composable(Routes.SETTINGS) { entry -> SettingsRoute(onBack = { nav.popFrom(entry) }) }
    }
}

private fun NavHostController.navigateSingle(route: String) = navigate(route) { launchSingleTop = true }

/** Pops [entry] only if it is still the resumed top entry, so a double tap on Back cannot pop the remote screen. */
private fun NavHostController.popFrom(entry: NavBackStackEntry) {
    if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) popBackStack()
}
