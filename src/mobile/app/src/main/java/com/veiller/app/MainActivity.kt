package com.veiller.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.veiller.app.data.push.AlertNotifications
import com.veiller.app.data.push.PushAlert
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import com.veiller.app.core.designsystem.theme.VeillerColors
import com.veiller.app.core.designsystem.theme.VeillerTheme
import com.veiller.app.navigation.VeillerNavHost
import com.veiller.app.navigation.startDestinationFor
import kotlinx.coroutines.flow.first

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as VeillerApplication).container
        val auth = container.authRepository
        AlertNotifications.ensureChannel(this)
        askForNotifications()
        handlePush(intent)
        setContent {
            VeillerTheme {
                // La primera pantalla depende de la sesión guardada en DataStore.
                val start by produceState<Any?>(initialValue = null) {
                    value = startDestinationFor(auth.session.first())
                }
                val destination = start
                if (destination == null) {
                    Box(Modifier.fillMaxSize().background(VeillerColors.Background))
                } else {
                    VeillerNavHost(startDestination = destination, session = auth.session, pendingAlert = container.pendingAlert)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handlePush(intent)
    }

    /** Una notificación tocada deja su alerta pendiente; la navegación la abre cuando hay sesión. */
    private fun handlePush(intent: Intent?) {
        val alertId = intent?.getStringExtra(PushAlert.EXTRA_ALERT_ID) ?: return
        val circleId = intent.getStringExtra(PushAlert.EXTRA_CIRCLE_ID) ?: return
        (application as VeillerApplication).container.pendingAlert.value = PushAlert(alertId, circleId, null)
        intent.removeExtra(PushAlert.EXTRA_ALERT_ID)
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
