package com.projectp.tvremote.ui.premium

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.projectp.tvremote.R
import com.projectp.tvremote.monetization.Monetization

/** Walks up the [ContextWrapper] chain to the hosting activity. */
fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Offer shown when a free user taps the locked shortcut editor. */
@Composable
fun UpgradeDialog(monetization: Monetization, onDismiss: () -> Unit) {
    val price by monetization.priceText.collectAsStateWithLifecycle()
    val activity = LocalContext.current.findActivity()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.premium_title)) },
        text = {
            Text(
                stringResource(R.string.premium_body) + "\n\n" +
                    if (price != null) stringResource(R.string.premium_terms, price!!) else stringResource(R.string.premium_price_unavailable),
            )
        },
        confirmButton = {
            TextButton(
                enabled = price != null && activity != null,
                onClick = {
                    activity?.let { monetization.purchase(it) }
                    onDismiss()
                },
            ) { Text(stringResource(R.string.premium_subscribe)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.premium_not_now)) } },
    )
}
