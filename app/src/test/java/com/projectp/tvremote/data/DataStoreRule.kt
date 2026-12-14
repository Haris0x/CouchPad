package com.projectp.tvremote.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.rules.ExternalResource
import java.io.File
import java.nio.file.Files

/** Provides a fresh file-backed Preferences DataStore per test; cleans up the temp dir afterwards. */
class DataStoreRule : ExternalResource() {
    private lateinit var dir: File
    private lateinit var scope: CoroutineScope

    lateinit var dataStore: DataStore<Preferences>
        private set

    /** Path of the backing file, e.g. for writing raw corrupt values. */
    val file: File get() = File(dir, "test.preferences_pb")

    override fun before() {
        dir = Files.createTempDirectory("tvremote-ds").toFile()
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { file }
    }

    override fun after() {
        scope.cancel()
        dir.deleteRecursively()
    }
}
