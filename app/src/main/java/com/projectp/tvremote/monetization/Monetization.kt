package com.projectp.tvremote.monetization

import android.app.Activity
import kotlinx.coroutines.flow.StateFlow

/**
 * Ads and the paid upgrade. The `play` and `github` build flavors each provide [createMonetization]
 * (see the flavor source sets); the rest of the app only talks to this interface.
 */
interface Monetization {
    /** True when the user has the paid upgrade (or this build has no ads at all): no ads, shortcut editing unlocked. */
    val premium: StateFlow<Boolean>

    /** True when an ad may be requested (consent given or not required, ad SDK ready). Always false without ads. */
    val adsAllowed: StateFlow<Boolean>

    /** Localised yearly price for the upgrade, or null while unknown or unavailable. */
    val priceText: StateFlow<String?>

    /** True when the user must be offered a way to change their ad privacy choices (EU/UK consent). */
    val privacyOptionsRequired: StateFlow<Boolean>

    /** Called from the main activity's onStart: refresh purchases and (re)check ad consent. */
    fun onActivityStart(activity: Activity)

    /** Opens the purchase flow for the yearly upgrade. */
    fun purchase(activity: Activity)

    /** Opens the ad privacy choices form. */
    fun showPrivacyOptions(activity: Activity)
}
