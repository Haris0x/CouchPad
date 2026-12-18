package com.projectp.tvremote.monetization

import androidx.compose.foundation.clickable
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.projectp.tvremote.R
import com.projectp.tvremote.ui.premium.findActivity

@Composable
internal fun PrivacyOptionsRow(monetization: Monetization) {
    val required by monetization.privacyOptionsRequired.collectAsStateWithLifecycle()
    if (!required) return
    val activity = LocalContext.current.findActivity() ?: return
    ListItem(
        headlineContent = { Text(stringResource(R.string.settings_ad_privacy)) },
        modifier = Modifier.clickable { monetization.showPrivacyOptions(activity) },
    )
}
