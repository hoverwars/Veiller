package com.veiller.app.data.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.veiller.app.VeillerApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Recibe los mensajes de datos de FCM: arma y muestra la notificación de la alerta. */
class VeillerMessagingService : FirebaseMessagingService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(message: RemoteMessage) {
        PushAlert.from(message.data)?.let { AlertNotifications.show(applicationContext, it) }
    }

    override fun onNewToken(token: String) {
        val container = (application as VeillerApplication).container
        scope.launch { container.pushTokens.register(token) }
    }
}
