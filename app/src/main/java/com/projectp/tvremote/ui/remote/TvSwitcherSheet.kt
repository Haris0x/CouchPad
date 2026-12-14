package com.projectp.tvremote.ui.remote

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.projectp.tvremote.R
import com.projectp.tvremote.data.PairedTv

/** Lists paired TVs: tap to switch, rename, forget (with confirmation), or pair another. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvSwitcherSheet(
    tvs: List<PairedTv>,
    currentTvId: String?,
    onSelect: (PairedTv) -> Unit,
    onRename: (PairedTv, String) -> Unit,
    onForget: (PairedTv) -> Unit,
    onPairAnother: () -> Unit,
    onDismiss: () -> Unit,
) {
    var renamingId by rememberSaveable { mutableStateOf<String?>(null) }
    var forgettingId by rememberSaveable { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Text(
                stringResource(R.string.your_tvs),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            tvs.forEach { tv ->
                val current = tv.id == currentTvId
                ListItem(
                    headlineContent = { Text(tv.name) },
                    supportingContent = { Text(tv.host) },
                    leadingContent = {
                        if (current) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = stringResource(R.string.current_tv),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            Icon(Icons.Filled.Tv, contentDescription = null)
                        }
                    },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { renamingId = tv.id }) {
                                Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.rename_tv))
                            }
                            IconButton(onClick = { forgettingId = tv.id }) {
                                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.forget_tv))
                            }
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.clickable(role = Role.Button) { onSelect(tv) },
                )
            }
            FilledTonalButton(
                onClick = onPairAnother,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text(stringResource(R.string.pair_another_tv), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }

    tvs.firstOrNull { it.id == renamingId }?.let { tv ->
        RenameDialog(
            initialName = tv.name,
            onConfirm = { name ->
                onRename(tv, name)
                renamingId = null
            },
            onDismiss = { renamingId = null },
        )
    }

    tvs.firstOrNull { it.id == forgettingId }?.let { tv ->
        AlertDialog(
            onDismissRequest = { forgettingId = null },
            title = { Text(stringResource(R.string.forget_tv_title, tv.name)) },
            text = { Text(stringResource(R.string.forget_tv_body)) },
            confirmButton = {
                TextButton(onClick = {
                    onForget(tv)
                    forgettingId = null
                }) { Text(stringResource(R.string.forget_tv)) }
            },
            dismissButton = { TextButton(onClick = { forgettingId = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun RenameDialog(initialName: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rename_tv_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.tv_name)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
