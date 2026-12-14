package com.projectp.tvremote.ui.remote

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.projectp.tvremote.R
import com.projectp.tvremote.protocol.remote.KeyCodes

/** Android key codes the keyboard sheet sends as keys. */
private const val KEYCODE_DEL = 67
private const val KEYCODE_ENTER = 66

/**
 * Phone-side text field for typing on the TV. Each change replaces the TV field's text
 * ("live typing"); clearing the phone field, or backspace on an empty one, sends delete keys;
 * Send (button or keyboard action) sends Enter. Phone volume keys keep controlling the TV
 * while this sheet has focus.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeyboardSheet(
    connected: Boolean,
    textFieldActive: Boolean,
    onSendText: (String) -> Unit,
    onKey: (keyCode: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun change(new: String) {
        when (val edit = keyboardEdit(text, new)) {
            KeyboardEdit.None -> Unit
            is KeyboardEdit.ReplaceText -> onSendText(edit.text)
            is KeyboardEdit.DeleteKeys -> repeat(edit.count) { onKey(KEYCODE_DEL) }
        }
        text = new
    }

    fun send() {
        // Live typing has already put the text on the TV; Send only submits it.
        onKey(KEYCODE_ENTER)
        text = "" // a fresh start for the next entry; nothing is deleted on the TV
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal) },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            Text(stringResource(R.string.keyboard_label), style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = ::change,
                    singleLine = true,
                    supportingText = {
                        Text(
                            stringResource(
                                when {
                                    !connected -> R.string.not_connected
                                    !textFieldActive -> R.string.keyboard_hint_select_field
                                    else -> R.string.keyboard_hint_live
                                },
                            ),
                        )
                    },
                    trailingIcon = {
                        IconButton(onClick = { if (text.isEmpty()) onKey(KEYCODE_DEL) else change(text.dropLast(1)) }) {
                            Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = stringResource(R.string.keyboard_delete))
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .onPreviewKeyEvent { event ->
                            val down = event.type == KeyEventType.KeyDown
                            val volumeKey = when (event.key) {
                                Key.VolumeUp -> KeyCodes.VOLUME_UP
                                Key.VolumeDown -> KeyCodes.VOLUME_DOWN
                                else -> null
                            }
                            when {
                                volumeKey != null && connected -> {
                                    if (down) onKey(volumeKey)
                                    true // consume key-up too, so the phone volume stays untouched
                                }
                                down && event.key == Key.Backspace && text.isEmpty() -> {
                                    onKey(KEYCODE_DEL)
                                    true
                                }
                                else -> false
                            }
                        },
                )
                FilledIconButton(onClick = ::send, modifier = Modifier.padding(bottom = 20.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.keyboard_send))
                }
            }
            // Inside the sheet's own composition, so the text field is attached when this runs.
            LaunchedEffect(Unit) {
                focusRequester.requestFocus()
                keyboard?.show()
            }
        }
    }
}
