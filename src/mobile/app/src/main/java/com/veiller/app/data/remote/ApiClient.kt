package com.veiller.app.data.remote

import com.veiller.app.BuildConfig
import com.veiller.app.data.session.SessionStore
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** Un único cliente HTTP para toda la API, con el token de sesión añadido y renovado automáticamente. */
class ApiClient(store: SessionStore) {
    private val json = Json { ignoreUnknownKeys = true }

    // Solo método, URL y código: ni cuerpos ni tokens en logcat.
    private val logging = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
    }

    /** La renovación usa un cliente sin autenticación para no llamarse a sí misma. */
    private val tokens = TokenProvider(
        store,
        retrofit(OkHttpClient.Builder().addInterceptor(logging).build()).create(AuthApi::class.java),
    )

    private val authed = retrofit(
        OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(tokens))
            .addInterceptor(logging)
            .authenticator(TokenAuthenticator(tokens))
            .build(),
    )

    val authApi: AuthApi = authed.create(AuthApi::class.java)
    val circlesApi: CirclesApi = authed.create(CirclesApi::class.java)
    val patientsApi: PatientsApi = authed.create(PatientsApi::class.java)
    val consentsApi: ConsentsApi = authed.create(ConsentsApi::class.java)
    val elderApi: ElderApi = authed.create(ElderApi::class.java)
    val alertsApi: AlertsApi = authed.create(AlertsApi::class.java)
    val locationApi: LocationApi = authed.create(LocationApi::class.java)
    val planApi: PlanApi = authed.create(PlanApi::class.java)
    val healthSyncApi: com.veiller.app.data.sync.HealthSyncApi = authed.create(com.veiller.app.data.sync.HealthSyncApi::class.java)

    private fun retrofit(client: OkHttpClient) = Retrofit.Builder()
        .baseUrl(BuildConfig.API_BASE_URL)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
}
