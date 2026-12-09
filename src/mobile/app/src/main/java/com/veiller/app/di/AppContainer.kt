package com.veiller.app.di

import android.content.Context
import com.veiller.app.data.health.HealthConnectGateway
import com.veiller.app.data.health.HealthConnectRepository
import com.veiller.app.data.remote.ApiAuthRepository
import com.veiller.app.data.remote.ApiCircleRepository
import com.veiller.app.data.remote.ApiClient
import com.veiller.app.data.remote.ApiConsentRepository
import com.veiller.app.data.remote.ApiElderRepository
import com.veiller.app.data.remote.ApiPatientRepository
import com.veiller.app.data.repository.AuthRepository
import com.veiller.app.data.repository.CircleRepository
import com.veiller.app.data.repository.ConsentRepository
import com.veiller.app.data.repository.ElderRepository
import com.veiller.app.data.repository.HealthRepository
import com.veiller.app.data.repository.PatientRepository
import com.veiller.app.data.session.SessionStore
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Inyección de dependencias manual. */
class AppContainer(context: Context) {
    private val sessionStore = SessionStore(context.applicationContext)
    private val api = ApiClient(sessionStore)
    private val circles = ApiCircleRepository(api.circlesApi)
    private val patients = ApiPatientRepository(api.patientsApi)

    val authRepository: AuthRepository = ApiAuthRepository(api.authApi, sessionStore)
    val circleRepository: CircleRepository = circles
    val patientRepository: PatientRepository = patients
    val consentRepository: ConsentRepository = ApiConsentRepository(api.consentsApi)
    val elderRepository: ElderRepository = ApiElderRepository(api.elderApi)
    val healthRepository: HealthRepository = HealthConnectRepository(HealthConnectGateway(context))

    init {
        // Lo que está en memoria pertenece al usuario con sesión.
        MainScope().launch {
            sessionStore.session.map { it?.user?.id }.distinctUntilChanged().collect {
                circles.clear()
                patients.clear()
            }
        }
    }
}
