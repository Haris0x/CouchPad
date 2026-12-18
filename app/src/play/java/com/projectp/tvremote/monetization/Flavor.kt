package com.projectp.tvremote.monetization

import android.content.Context
import android.view.View
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.projectp.tvremote.BuildConfig
import com.projectp.tvremote.TvRemoteApp
import kotlinx.coroutines.CoroutineScope

fun createMonetization(context: Context, scope: CoroutineScope): Monetization = PlayMonetization(context, scope)

/**
 * The pinned banner under the top bar. Collapses (takes no space) until an ad has loaded, and stays
 * collapsed when none is available, so there is never an empty strip.
 */
@Composable
fun AdBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val widthDp = LocalConfiguration.current.screenWidthDp
    val adView = remember(context, widthDp) {
        AdView(context).apply {
            setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp))
            adUnitId = BuildConfig.ADMOB_BANNER_ID
            visibility = View.GONE
            adListener = object : AdListener() {
                override fun onAdLoaded() {
                    visibility = View.VISIBLE
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    visibility = View.GONE
                }
            }
            loadAd(AdRequest.Builder().build())
        }
    }
    DisposableEffect(adView) { onDispose { adView.destroy() } }
    AndroidView(factory = { adView }, modifier = modifier.fillMaxWidth())
}

/** Settings row to reopen the ad privacy choices form, shown only where consent applies. */
@Composable
fun MonetizationSettings() {
    val context = LocalContext.current
    val monetization = (context.applicationContext as? TvRemoteApp)?.container?.monetization ?: return
    PrivacyOptionsRow(monetization)
}
