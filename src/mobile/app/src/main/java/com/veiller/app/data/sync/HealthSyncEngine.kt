package com.veiller.app.data.sync

import android.os.Build
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.SleepSessionRecord
import com.veiller.app.BuildConfig
import com.veiller.app.core.model.HealthDataType
import com.veiller.app.data.health.HealthAvailability
import com.veiller.app.data.health.HealthConnectGateway
import com.veiller.app.data.health.HealthPermissions
import com.veiller.app.data.repository.ConsentRepository
import com.veiller.app.data.repository.HealthRepository
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

sealed interface SyncOutcome {
    /** Todo enviado; [items] son los elementos aceptados por el servidor. */
    data class Sent(val items: Int) : SyncOutcome

    /** Nada que hacer ahora (Health Connect no disponible, sin permisos, sin rol de adulto mayor...). */
    data class Skipped(val reason: String) : SyncOutcome

    /** Fallo pasajero (red, servidor): conviene reintentar. */
    data object Retry : SyncOutcome

    /** Fallo que reintentar no arregla (por ejemplo 403): se espera a la siguiente ejecución periódica. */
    data class Failed(val code: Int) : SyncOutcome
}

/**
 * Lee de Health Connect lo ocurrido desde el último envío (con margen) y lo sube a /health/sync.
 * El servidor es idempotente, así que releer una ventana que se solapa es seguro.
 */
class HealthSyncEngine(
    private val gateway: HealthConnectGateway,
    private val health: HealthRepository,
    private val api: HealthSyncApi,
    private val consents: ConsentRepository,
    private val screenTime: ScreenTimeSource,
    private val state: SyncStateStore,
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    suspend fun run(): SyncOutcome {
        if (health.availability() != HealthAvailability.AVAILABLE) return SyncOutcome.Skipped("Health Connect no disponible")
        val granted = consents.getConsents().getOrNull()
            ?.filter { it.granted }?.mapTo(mutableSetOf()) { it.type }
            ?: return SyncOutcome.Retry
        return try {
            send(granted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            if (e.code() == 429 || e.code() >= 500 || e.code() == 408) SyncOutcome.Retry else SyncOutcome.Failed(e.code())
        } catch (_: IOException) {
            SyncOutcome.Retry
        } catch (_: SecurityException) {
            SyncOutcome.Skipped("Permiso de Health Connect revocado")
        } catch (_: IllegalStateException) {
            // Cuota de Health Connect u otro fallo local: se reintenta más tarde.
            SyncOutcome.Retry
        }
    }

    private suspend fun send(consented: Set<HealthDataType>): SyncOutcome {
        val now = clock.instant()
        val permissions = gateway.grantedPermissions()
        fun allowed(type: HealthDataType) = permissions.containsAll(HealthPermissions.forType(type))
        val start = windowStart(now, state.lastSuccess())

        val heartRate = if (HealthDataType.HEART_RATE in consented && allowed(HealthDataType.HEART_RATE)) {
            SyncPayload.heartRate(gateway.recordsBetween(HeartRateRecord::class, start, now))
        } else emptyList()
        val steps = if (allowed(HealthDataType.STEPS)) SyncPayload.steps(gateway.stepsByHour(SyncPayload.hourFloor(start), now)) else emptyList()
        val sleep = if (HealthDataType.SLEEP in consented && allowed(HealthDataType.SLEEP)) {
            SyncPayload.sleep(gateway.recordsBetween(SleepSessionRecord::class, start, now))
        } else emptyList()
        val spo2 = if (HealthDataType.SPO2 in consented && allowed(HealthDataType.SPO2)) {
            SyncPayload.spo2(gateway.recordsBetween(OxygenSaturationRecord::class, start, now))
        } else emptyList()
        val pressure = if (HealthDataType.BLOOD_PRESSURE in consented && allowed(HealthDataType.BLOOD_PRESSURE)) {
            SyncPayload.bloodPressure(gateway.recordsBetween(BloodPressureRecord::class, start, now))
        } else emptyList()
        val screen = if (HealthDataType.SCREEN_TIME in consented && screenTime.hasAccess()) {
            val today = LocalDate.now(clock)
            SyncPayload.screenTime(screenTime.minutesByDay(listOf(today.minusDays(1), today)))
        } else emptyList()
        // Un solo recorrido de Health Connect para la señal de vida, igual que la pantalla del adulto mayor.
        val watchLastSeenAt = health.readToday().lastWatchDataAt?.toString()

        val chunks = SyncPayload.chunkHeartRate(heartRate).ifEmpty { listOf(emptyList()) }
        var accepted = 0
        chunks.forEachIndexed { index, records ->
            val first = index == 0
            val response = api.sync(
                SyncRequestDto(
                    schemaVersion = SCHEMA_VERSION,
                    client = if (first) clientInfo() else null,
                    watchLastSeenAt = if (first) watchLastSeenAt else null,
                    heartRateRecords = records,
                    stepsHourly = if (first) steps else null,
                    sleepSessions = if (first) sleep else null,
                    spo2Samples = if (first) spo2 else null,
                    bloodPressureSamples = if (first) pressure else null,
                    screenTimeDays = if (first) screen else null,
                ),
            )
            with(response.accepted) {
                accepted += heartRateSamples + stepsHourly + sleepSessions + spo2Samples + bloodPressureSamples + screenTimeDays
            }
        }
        state.saveSuccess(now)
        return SyncOutcome.Sent(accepted)
    }

    private fun clientInfo() = SyncClientDto(BuildConfig.VERSION_NAME, Build.MANUFACTURER.take(60), Build.MODEL.take(60))

    companion object {
        const val SCHEMA_VERSION = 2

        /** Margen que se vuelve a leer: cubre bloques que el reloj termina de escribir después. */
        val OVERLAP: Duration = Duration.ofHours(6)

        /** Primera ejecución: tres días atrás; el servidor acepta como máximo 35. */
        val FIRST_WINDOW: Duration = Duration.ofDays(3)
        val MAX_WINDOW: Duration = Duration.ofDays(30)

        fun windowStart(now: Instant, lastSuccess: Instant?): Instant {
            val wanted = lastSuccess?.minus(OVERLAP) ?: now.minus(FIRST_WINDOW)
            return maxOf(wanted, now.minus(MAX_WINDOW))
        }
    }
}
