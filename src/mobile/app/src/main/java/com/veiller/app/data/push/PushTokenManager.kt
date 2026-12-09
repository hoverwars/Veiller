package com.veiller.app.data.push

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.veiller.app.data.remote.AlertsApi
import com.veiller.app.data.remote.DeviceTokenBody
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Registra el token FCM del teléfono en el servidor mientras haya un cuidador con sesión.
 * Si el proyecto no tiene google-services.json, Firebase no se inicializa y todo esto es un no-op.
 */
class PushTokenManager(private val context: Context, private val api: AlertsApi) {

    private var registered: String? = null

    private val available: Boolean
        get() = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

    private suspend fun currentToken(): String? {
        if (!available) return null
        return suspendCancellableCoroutine { cont ->
            FirebaseMessaging.getInstance().token.addOnCompleteListener { cont.resume(it.result.takeIf { _ -> it.isSuccessful }) }
        }
    }

    /** Idempotente: el servidor reasigna el token al usuario que llama. */
    suspend fun register(token: String? = null) {
        val value = token ?: currentToken() ?: return
        runCatching { api.registerToken(DeviceTokenBody(value)) }.onSuccess { registered = value }
    }

    /** Antes de cerrar sesión: este teléfono deja de recibir las alertas del usuario. */
    suspend fun unregister() {
        val value = registered ?: currentToken() ?: return
        runCatching { api.removeToken(DeviceTokenBody(value)) }
        registered = null
    }
}
