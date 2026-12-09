package com.veiller.app.data.sync

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.time.Instant

private val Context.syncDataStore by preferencesDataStore(name = "health_sync")

/** Hasta dónde llegó el último envío completo; el siguiente relee desde ahí con un margen. */
class SyncStateStore(private val context: Context) {
    suspend fun lastSuccess(): Instant? =
        context.syncDataStore.data.first()[LAST_SUCCESS]?.let(Instant::ofEpochMilli)

    suspend fun saveSuccess(at: Instant) {
        context.syncDataStore.edit { it[LAST_SUCCESS] = at.toEpochMilli() }
    }

    suspend fun clear() {
        context.syncDataStore.edit { it.clear() }
    }

    private companion object {
        val LAST_SUCCESS = longPreferencesKey("last_success_ms")
    }
}
