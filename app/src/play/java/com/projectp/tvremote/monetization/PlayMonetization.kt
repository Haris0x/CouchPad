package com.projectp.tvremote.monetization

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.projectp.tvremote.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Play build: AdMob banner (behind the EU consent form) and a yearly subscription that removes ads
 * and unlocks shortcut editing.
 *
 * The last known entitlement is cached so a paying user is not shown ads while billing starts up or
 * when offline; it is only revoked when Play positively reports that no active subscription exists.
 */
internal class PlayMonetization(
    context: Context,
    private val scope: CoroutineScope,
) : Monetization, PurchasesUpdatedListener {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _premium = MutableStateFlow(prefs.getBoolean(KEY_PREMIUM, false))
    override val premium: StateFlow<Boolean> = _premium

    private val _adsAllowed = MutableStateFlow(false)
    override val adsAllowed: StateFlow<Boolean> = _adsAllowed

    private val _price = MutableStateFlow<String?>(null)
    override val priceText: StateFlow<String?> = _price

    private val _privacyOptions = MutableStateFlow(false)
    override val privacyOptionsRequired: StateFlow<Boolean> = _privacyOptions

    private var productDetails: ProductDetails? = null
    private val adsInitialised = AtomicBoolean(false)

    private val billing: BillingClient = BillingClient.newBuilder(appContext)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    override fun onActivityStart(activity: Activity) {
        connectBilling()
        checkConsent(activity)
    }

    // --- Billing -----------------------------------------------------------------------------

    private fun connectBilling() {
        if (billing.isReady) {
            refreshPurchases()
            return
        }
        if (billing.connectionState == BillingClient.ConnectionState.CONNECTING) return
        billing.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                    Log.w(TAG, "Billing setup failed: ${result.debugMessage}")
                    return
                }
                loadProductDetails()
                refreshPurchases()
            }

            override fun onBillingServiceDisconnected() {
                // Retried on the next onActivityStart.
            }
        })
    }

    private fun loadProductDetails() {
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(BuildConfig.PREMIUM_PRODUCT_ID)
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        billing.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()) { result, queryResult ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) return@queryProductDetailsAsync
            productDetails = queryResult.productDetailsList.firstOrNull()
            _price.value = productDetails?.subscriptionOfferDetails?.firstOrNull()
                ?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice
        }
    }

    private fun refreshPurchases() {
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
        billing.queryPurchasesAsync(params) { result, purchases ->
            // On an error keep the cached state: never take a paying user's upgrade away over a failed query.
            if (result.responseCode == BillingClient.BillingResponseCode.OK) handlePurchases(purchases, authoritative = true)
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        if (result.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
            handlePurchases(purchases, authoritative = false)
        }
    }

    private fun handlePurchases(purchases: List<Purchase>, authoritative: Boolean) {
        val active = purchases.filter {
            it.purchaseState == Purchase.PurchaseState.PURCHASED && BuildConfig.PREMIUM_PRODUCT_ID in it.products
        }
        active.filterNot { it.isAcknowledged }.forEach { purchase ->
            billing.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()) { }
        }
        if (active.isNotEmpty()) {
            setPremium(true)
        } else if (authoritative) {
            setPremium(false)
        }
    }

    private fun setPremium(value: Boolean) {
        _premium.value = value
        prefs.edit().putBoolean(KEY_PREMIUM, value).apply()
    }

    override fun purchase(activity: Activity) {
        val details = productDetails
        val offerToken = details?.subscriptionOfferDetails?.firstOrNull()?.offerToken
        if (details == null || offerToken == null) {
            connectBilling()
            return
        }
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(details)
                        .setOfferToken(offerToken)
                        .build()
                )
            )
            .build()
        billing.launchBillingFlow(activity, params)
    }

    // --- Ads and consent ---------------------------------------------------------------------

    private fun checkConsent(activity: Activity) {
        val info = UserMessagingPlatform.getConsentInformation(activity)
        // A consent decision from an earlier session allows ads straight away.
        if (info.canRequestAds()) initAds()
        info.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error ->
                    if (error != null) Log.w(TAG, "Consent form: ${error.message}")
                    onConsentResolved(info)
                }
            },
            { error ->
                Log.w(TAG, "Consent info update failed: ${error.message}")
                onConsentResolved(info)
            },
        )
    }

    private fun onConsentResolved(info: ConsentInformation) {
        _privacyOptions.value =
            info.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        if (info.canRequestAds()) initAds()
    }

    private fun initAds() {
        if (!adsInitialised.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            MobileAds.initialize(appContext)
            _adsAllowed.value = true
        }
    }

    override fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
            if (error != null) Log.w(TAG, "Privacy options form: ${error.message}")
        }
    }

    private companion object {
        const val TAG = "PlayMonetization"
        const val PREFS = "monetization"
        const val KEY_PREMIUM = "premium"
    }
}
