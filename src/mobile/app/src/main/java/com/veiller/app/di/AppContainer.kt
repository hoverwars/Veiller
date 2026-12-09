package com.veiller.app.di

import android.content.Context
import com.veiller.app.core.model.Role
import com.veiller.app.data.health.HealthConnectGateway
import com.veiller.app.data.health.HealthConnectRepository
import com.veiller.app.data.remote.ApiAlertRepository
import com.veiller.app.data.location.LocationGateway
import com.veiller.app.data.location.LocationSyncEngine
import com.veiller.app.data.location.LocationSyncScheduler
import com.veiller.app.data.push.PushAlert
import com.veiller.app.data.push.PushTokenManager
import com.veiller.app.data.remote.ApiAuthRepository
import com.veiller.app.data.remote.ApiLocationRepository
import com.veiller.app.data.remote.ApiPlanRepository
import com.veiller.app.data.repository.PlanRepository
import com.veiller.app.data.repository.LocationRepository
import com.veiller.app.data.remote.ApiCircleRepository
import com.veiller.app.data.remote.ApiClient
import com.veiller.app.data.remote.ApiConsentRepository
import com.veiller.app.data.remote.ApiElderRepository
import com.veiller.app.data.remote.ApiPatientRepository
import com.veiller.app.data.repository.AlertRepository
import com.veiller.app.data.repository.AuthRepository
import com.veiller.app.data.repository.CircleRepository
import com.veiller.app.data.repository.ConsentRepository
import com.veiller.app.data.repository.ElderRepository
import com.veiller.app.data.repository.HealthRepository
import com.veiller.app.data.repository.PatientRepository
import com.veiller.app.data.session.SessionStore
import com.veiller.app.data.sync.HealthSyncEngine
import com.veiller.app.data.sync.HealthSyncScheduler
import com.veiller.app.data.sync.SyncStateStore
import com.veiller.app.data.sync.UsageStatsScreenTime
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Inyección de dependencias manual. */
class AppContainer(context: Context) {
    private val sessionStore = SessionStore(context.applicationContext)
    private val api = ApiClient(sessionStore)
    private val circles = ApiCircleRepository(api.circlesApi)
    private val patients = ApiPatientRepository(api.patientsApi)
    private val alertsRepo = ApiAlertRepository(api.alertsApi)

    val locationGateway = LocationGateway(context.applicationContext)
    val planRepository: PlanRepository by lazy { ApiPlanRepository(api.planApi, circleRepository) }
    val locationRepository: LocationRepository = ApiLocationRepository(api.locationApi)
    val locationSyncScheduler = LocationSyncScheduler(context.applicationContext)
    val locationSyncEngine = LocationSyncEngine(locationGateway, api.locationApi)

    val pushTokens = PushTokenManager(context.applicationContext, api.alertsApi)

    /** Alerta tocada en una notificación: la navegación la consume al abrirse. */
    val pendingAlert = MutableStateFlow<PushAlert?>(null)

    val authRepository: AuthRepository = ApiAuthRepository(api.authApi, sessionStore, beforeLogout = { pushTokens.unregister() })
    val circleRepository: CircleRepository = circles
    val patientRepository: PatientRepository = patients
    val alertRepository: AlertRepository = alertsRepo
    val consentRepository: ConsentRepository = ApiConsentRepository(api.consentsApi)
    val elderRepository: ElderRepository = ApiElderRepository(api.elderApi)
    private val healthGateway = HealthConnectGateway(context)
    val healthRepository: HealthRepository = HealthConnectRepository(healthGateway)
    val screenTimeSource = UsageStatsScreenTime(context)
    private val syncState = SyncStateStore(context.applicationContext)
    val healthSyncScheduler = HealthSyncScheduler(context)
    val healthSyncEngine = HealthSyncEngine(
        gateway = healthGateway,
        health = healthRepository,
        api = api.healthSyncApi,
        consents = consentRepository,
        screenTime = screenTimeSource,
        state = syncState,
    )

    init {
        // Lo que está en memoria pertenece al usuario con sesión.
        MainScope().launch {
            sessionStore.session.map { it?.user?.id }.distinctUntilChanged().collect {
                circles.clear()
                patients.clear()
                alertsRepo.clear()
                syncState.clear()
            }
        }
        // El cuidador con sesión recibe las alertas por push.
        MainScope().launch {
            sessionStore.session.map { it?.takeIf { s -> s.onboardingCompleted }?.user?.role }.distinctUntilChanged().collect { role ->
                if (role == Role.CAREGIVER) pushTokens.register()
            }
        }
        // El teléfono del adulto mayor envía sus datos de salud mientras haya sesión; los demás no suben nada.
        MainScope().launch {
            sessionStore.session.map { it?.takeIf { s -> s.onboardingCompleted }?.user?.role }.distinctUntilChanged().collect { role ->
                if (role == Role.ELDER) {
                    healthSyncScheduler.schedule()
                    locationSyncScheduler.schedule()
                } else {
                    healthSyncScheduler.cancel()
                    locationSyncScheduler.cancel()
                }
            }
        }
    }
}
