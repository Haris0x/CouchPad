package com.projectp.tvremote.ui.shortcuts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.projectp.tvremote.R
import com.projectp.tvremote.data.AppCatalog
import com.projectp.tvremote.data.Shortcut
import com.projectp.tvremote.ui.theme.TvRemoteTheme

@Composable
fun ShortcutEditorRoute(onBack: () -> Unit, viewModel: ShortcutEditorViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ShortcutEditorScreen(
        state = state,
        onAdd = viewModel::add,
        onRemove = { viewModel.remove(it.id) },
        onMove = viewModel::move,
        onAddCustom = viewModel::addCustom,
        onBack = onBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShortcutEditorScreen(
    state: ShortcutEditorState,
    onAdd: (Shortcut) -> Unit,
    onRemove: (Shortcut) -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
    onAddCustom: (label: String, link: String) -> Unit,
    onBack: () -> Unit,
) {
    var showCustom by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.shortcuts_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        if (!state.loaded) return@Scaffold
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            item { SectionHeader(stringResource(R.string.shortcuts_current)) }
            if (state.current.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.shortcuts_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
            itemsIndexed(state.current, key = { _, s -> "current-${s.id}" }) { index, shortcut ->
                ListItem(
                    headlineContent = { Text(shortcut.label) },
                    supportingContent = { Text(shortcut.link, maxLines = 1) },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { onMove(index, index - 1) }, enabled = index > 0) {
                                Icon(
                                    Icons.Filled.ArrowUpward,
                                    contentDescription = stringResource(R.string.shortcut_move_up, shortcut.label),
                                )
                            }
                            IconButton(onClick = { onMove(index, index + 1) }, enabled = index < state.current.lastIndex) {
                                Icon(
                                    Icons.Filled.ArrowDownward,
                                    contentDescription = stringResource(R.string.shortcut_move_down, shortcut.label),
                                )
                            }
                            IconButton(onClick = { onRemove(shortcut) }) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.shortcut_remove, shortcut.label),
                                )
                            }
                        }
                    },
                )
            }
            item {
                FilledTonalButton(
                    onClick = { showCustom = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text(stringResource(R.string.shortcuts_add_custom), modifier = Modifier.padding(start = 8.dp))
                }
            }
            if (state.catalogue.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.shortcuts_catalogue)) }
                items(state.catalogue, key = { "catalogue-${it.id}" }) { shortcut ->
                    val addLabel = stringResource(R.string.shortcut_add, shortcut.label)
                    ListItem(
                        headlineContent = { Text(shortcut.label) },
                        trailingContent = { Icon(Icons.Filled.Add, contentDescription = addLabel) },
                        modifier = Modifier.clickable(role = Role.Button, onClickLabel = addLabel) { onAdd(shortcut) },
                    )
                }
            }
        }
    }

    if (showCustom) {
        CustomShortcutDialog(
            onAdd = { label, link ->
                onAddCustom(label, link)
                showCustom = false
            },
            onDismiss = { showCustom = false },
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** Label + package name or link; the link is validated with [AppCatalog.linkFromUserInput]. */
@Composable
private fun CustomShortcutDialog(onAdd: (label: String, link: String) -> Unit, onDismiss: () -> Unit) {
    var label by rememberSaveable { mutableStateOf("") }
    var input by rememberSaveable { mutableStateOf("") }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    val link = AppCatalog.linkFromUserInput(input)
    val labelError = showErrors && label.isBlank()
    val linkError = showErrors && link == null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.custom_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(stringResource(R.string.custom_label)) },
                    isError = labelError,
                    supportingText = { if (labelError) Text(stringResource(R.string.custom_label_error)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text(stringResource(R.string.custom_link)) },
                    isError = linkError,
                    supportingText = {
                        Text(stringResource(if (linkError) R.string.custom_link_error else R.string.custom_link_help))
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (label.isNotBlank() && link != null) onAdd(label, link) else showErrors = true
            }) { Text(stringResource(R.string.custom_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Preview(showSystemUi = true)
@Composable
private fun ShortcutEditorPreview() {
    TvRemoteTheme {
        ShortcutEditorScreen(
            state = ShortcutEditorState(AppCatalog.defaults, AppCatalog.all.drop(4), loaded = true),
            onAdd = {}, onRemove = {}, onMove = { _, _ -> }, onAddCustom = { _, _ -> }, onBack = {},
        )
    }
}
