package com.projectp.tvremote.ui.remote

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.projectp.tvremote.R
import com.projectp.tvremote.data.Shortcut

/** Horizontal row of app shortcuts; the last chip opens the shortcut editor. */
@Composable
fun ShortcutRow(
    shortcuts: List<Shortcut>,
    onLaunch: (Shortcut) -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
    editLocked: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
) {
    LazyRow(
        modifier = modifier,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(shortcuts, key = { it.id }) { shortcut ->
            SuggestionChip(onClick = { onLaunch(shortcut) }, label = { Text(shortcut.label) })
        }
        item(key = "shortcut-row-edit") {
            AssistChip(
                onClick = onEdit,
                label = { Text(stringResource(R.string.edit_shortcuts)) },
                leadingIcon = {
                    Icon(
                        if (editLocked) Icons.Filled.Lock else Icons.Filled.Edit,
                        contentDescription = if (editLocked) stringResource(R.string.edit_shortcuts_locked) else null,
                        modifier = Modifier.size(AssistChipDefaults.IconSize),
                    )
                },
            )
        }
    }
}
