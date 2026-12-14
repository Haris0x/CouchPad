package com.projectp.tvremote.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore

/** The app's single Preferences DataStore, shared by all stores. A corrupt file is replaced by empty preferences. */
val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "tvremote",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)
