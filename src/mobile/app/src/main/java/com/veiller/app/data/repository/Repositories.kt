package com.veiller.app.data.repository

import com.veiller.app.core.model.Alert
import com.veiller.app.core.model.AlertResolution
import com.veiller.app.core.model.AlertRule
import com.veiller.app.core.model.Circle
import com.veiller.app.core.model.PatientLocation
import com.veiller.app.core.model.Zone
import com.veiller.app.core.model.CirclePreview
import com.veiller.app.core.model.ConsentItem
import com.veiller.app.core.model.ElderHome
import com.veiller.app.core.model.HealthDataType
import com.veiller.app.core.model.HistoryRange
import com.veiller.app.core.model.InviteCode
import com.veiller.app.core.model.PatientHistory
import com.veiller.app.core.model.PatientSummary
import com.veiller.app.core.model.Role
import com.veiller.app.core.model.Session
import com.veiller.app.core.model.User
import com.veiller.app.data.health.HealthAvailability
import com.veiller.app.data.health.HealthSnapshot
import kotlinx.coroutines.flow.Flow

/*
 * Contratos de datos de la app. Los implementa data/remote sobre la API; los Fake* de data/fake
 * sirven para pruebas sin servidor.
 */

interface AuthRepository {
    /** Emite null cuando no hay sesión iniciada. */
    val session: Flow<Session?>

    suspend fun register(fullName: String, email: String, password: String, role: Role): Result<User>
    suspend fun login(email: String, password: String): Result<User>
    suspend fun completeOnboarding()
    suspend fun logout()
}

interface ConsentRepository {
    /** Consentimientos del adulto mayor dueño del círculo indicado, o del usuario actual si es null. */
    suspend fun getConsents(circleId: String? = null): Result<List<ConsentItem>>
    suspend fun saveConsents(items: List<ConsentItem>): Result<Unit>
}

interface CircleRepository {
    /** Círculo del adulto mayor con la sesión iniciada. */
    suspend fun ownCircleId(): Result<String>

    /** Emite null hasta que [refreshCircle] cargue el círculo. */
    fun observeCircle(circleId: String): Flow<Circle?>
    suspend fun refreshCircle(circleId: String): Result<Unit>
    suspend fun generateInviteCode(circleId: String): Result<InviteCode>
    suspend fun findByCode(code: String): Result<CirclePreview>
    suspend fun requestToJoin(code: String): Result<Unit>
    suspend fun approveRequest(circleId: String, requestId: String): Result<Unit>
    suspend fun rejectRequest(circleId: String, requestId: String): Result<Unit>
    suspend fun removeMember(circleId: String, userId: String): Result<Unit>
}

interface PatientRepository {
    /** Emite null hasta que [refreshPatients] cargue la lista. */
    fun observePatients(): Flow<List<PatientSummary>?>
    suspend fun refreshPatients(): Result<Unit>
    suspend fun getPatient(circleId: String): Result<PatientSummary>
    suspend fun getHistory(circleId: String, range: HistoryRange): Result<PatientHistory>
}

interface ElderRepository {
    suspend fun getHome(): Result<ElderHome>
}

/**
 * Datos de salud leídos en el teléfono del adulto mayor (Health Connect), no del
 * backend. Solo se usa con el rol ELDER.
 */
interface HealthRepository {
    fun availability(): HealthAvailability

    /** Permisos de Health Connect que hay que pedir para leer estos tipos. */
    fun permissionsFor(types: Collection<HealthDataType>): Set<String>

    /** Tipos (de los que se leen por Health Connect) cuyo permiso no está concedido. */
    suspend fun missingPermissions(types: Collection<HealthDataType>): Set<HealthDataType>

    suspend fun readToday(): HealthSnapshot
}

/** Suscripción Premium del círculo. Cada operación refresca el círculo para que la pantalla vea el resultado. */
interface PlanRepository {
    /** [purchaseToken] es el de un pago simulado ("sim_..."). */
    suspend fun subscribe(circleId: String, purchaseToken: String): Result<Unit>
    suspend fun cancel(circleId: String): Result<Unit>
    suspend fun takeOver(circleId: String, purchaseToken: String): Result<Unit>
    suspend fun keepMembers(circleId: String, userIds: List<String>): Result<Unit>
}

interface LocationRepository {
    /** Última posición del paciente; null cuando no hay (o el consentimiento está retirado). */
    suspend fun getLocation(circleId: String): Result<PatientLocation?>
    suspend fun setZone(circleId: String, zone: Zone): Result<Unit>
    suspend fun clearZone(circleId: String): Result<Unit>
    /** El adulto mayor pide ayuda; [position] se adjunta si hay permiso. */
    suspend fun askForHelp(latitude: Double?, longitude: Double?, accuracyMeters: Int?): Result<Unit>
}

interface AlertRepository {
    /** Alertas de todos los círculos que sigue el cuidador, las más recientes primero; null hasta la primera carga. */
    fun observeAlerts(): Flow<List<Alert>?>
    suspend fun refreshAlerts(): Result<Unit>
    suspend fun getAlert(circleId: String, alertId: String): Result<Alert>
    suspend fun markSeen(circleId: String, alertId: String): Result<Unit>
    suspend fun resolve(circleId: String, alertId: String, resolution: AlertResolution): Result<Unit>
    suspend fun getRules(circleId: String): Result<List<AlertRule>>
    suspend fun saveRules(circleId: String, rules: List<AlertRule>): Result<List<AlertRule>>
}

class AppError(message: String) : Exception(message)
