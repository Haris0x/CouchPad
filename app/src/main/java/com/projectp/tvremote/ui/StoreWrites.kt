package com.projectp.tvremote.ui

import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.projectp.tvremote.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Runs a store write in [viewModelScope]. A failure (disk full, corrupt file, …) does not crash
 * the app: the change is dropped and a short "couldn't save" message is shown.
 */
internal fun AndroidViewModel.launchStoreWrite(write: suspend () -> Unit): Job = viewModelScope.launch {
    try {
        write()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // viewModelScope runs on the main thread, so the toast can be shown directly.
        Toast.makeText(getApplication(), R.string.could_not_save_change, Toast.LENGTH_SHORT).show()
    }
}
