package com.projectp.tvremote.monetization

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** GitHub build: no ads, no billing, everything unlocked. */
private object Unlocked : Monetization {
    override val premium: StateFlow<Boolean> = MutableStateFlow(true)
    override val adsAllowed: StateFlow<Boolean> = MutableStateFlow(false)
    override val priceText: StateFlow<String?> = MutableStateFlow(null)
    override val privacyOptionsRequired: StateFlow<Boolean> = MutableStateFlow(false)
    override fun onActivityStart(activity: Activity) = Unit
    override fun purchase(activity: Activity) = Unit
    override fun showPrivacyOptions(activity: Activity) = Unit
}

@Suppress("UNUSED_PARAMETER")
fun createMonetization(context: Context, scope: CoroutineScope): Monetization = Unlocked

@Suppress("UNUSED_PARAMETER")
@Composable
fun AdBanner(modifier: Modifier = Modifier) = Unit

/** Extra rows on the settings screen; none in this build. */
@Composable
fun MonetizationSettings() = Unit
