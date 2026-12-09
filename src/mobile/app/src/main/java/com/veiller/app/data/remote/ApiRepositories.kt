package com.veiller.app.data.remote

import com.veiller.app.core.model.Alert
import com.veiller.app.core.model.AlertResolution
import com.veiller.app.core.model.AlertRule
import com.veiller.app.core.model.Circle
import com.veiller.app.core.model.CirclePreview
import com.veiller.app.core.model.ConsentItem
import com.veiller.app.core.model.ElderHome
import com.veiller.app.core.model.HistoryRange
import com.veiller.app.core.model.InviteCode
import com.veiller.app.core.model.PatientHistory
import com.veiller.app.core.model.PatientLocation
import com.veiller.app.core.model.PatientSummary
import com.veiller.app.core.model.Zone
import com.veiller.app.data.repository.AlertRepository
import com.veiller.app.data.repository.CircleRepository
import com.veiller.app.data.repository.LocationRepository
import com.veiller.app.data.repository.PlanRepository
import com.veiller.app.data.repository.ConsentRepository
import com.veiller.app.data.repository.ElderRepository
import com.veiller.app.data.repository.PatientRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.time.Instant
import java.time.ZoneId

class ApiCircleRepository(private val api: CirclesApi) : CircleRepository {

    private val circles = MutableStateFlow<Map<String, Circle>>(emptyMap())
    private var ownId: String? = null

    /** Olvida lo cargado al cambiar de usuario. */
    fun clear() {
        ownId = null
        circles.value = emptyMap()
    }

    override suspend fun ownCircleId(): Result<String> {
        ownId?.let { return Result.success(it) }
        return apiCall { store(api.own().toModel()).id.also { ownId = it } }
    }

    override fun observeCircle(circleId: String): Flow<Circle?> =
        circles.map { it[circleId] }.distinctUntilChanged()

    override suspend fun refreshCircle(circleId: String): Result<Unit> =
        apiCall { store(api.circle(circleId).toModel()) }.map { }

    override suspend fun generateInviteCode(circleId: String): Result<InviteCode> =
        apiCall { api.generateInviteCode(circleId).toModel() }

    override suspend fun findByCode(code: String): Result<CirclePreview> =
        apiCall(mapOf(404 to "No encontramos un círculo con ese código. Revisa que esté bien escrito.")) {
            api.preview(code).toModel()
        }

    override suspend fun requestToJoin(code: String): Result<Unit> =
        apiCall(
            mapOf(
                403 to "Solo un cuidador puede unirse a un círculo",
                404 to "No encontramos un círculo con ese código.",
                409 to "Ya eres miembro o ya tienes una solicitud pendiente",
            ),
        ) { api.requestToJoin(JoinRequestBody(code)) }

    override suspend fun approveRequest(circleId: String, requestId: String): Result<Unit> =
        mutate(
            circleId,
            mapOf(
                404 to "La solicitud ya no existe",
                409 to "Límite del plan alcanzado. Mejora a Premium o retira a un cuidador.",
            ),
        ) { api.approve(circleId, requestId) }

    override suspend fun rejectRequest(circleId: String, requestId: String): Result<Unit> =
        mutate(circleId, mapOf(404 to "La solicitud ya no existe")) { api.reject(circleId, requestId) }

    override suspend fun removeMember(circleId: String, userId: String): Result<Unit> =
        mutate(circleId) { api.removeMember(circleId, userId) }

    /** Tras un cambio se vuelve a leer el círculo, también si falló: lo mostrado puede estar desactualizado. */
    private suspend fun mutate(
        circleId: String,
        messages: Map<Int, String> = emptyMap(),
        block: suspend () -> Unit,
    ): Result<Unit> = apiCall(messages, block).also { refreshCircle(circleId) }

    private fun store(circle: Circle): Circle {
        circles.update { it + (circle.id to circle) }
        return circle
    }
}

class ApiPatientRepository(private val api: PatientsApi) : PatientRepository {

    private val patients = MutableStateFlow<List<PatientSummary>?>(null)

    fun clear() {
        patients.value = null
    }

    override fun observePatients(): Flow<List<PatientSummary>?> = patients

    override suspend fun refreshPatients(): Result<Unit> =
        apiCall { patients.value = api.patients().map { it.toModel() } }

    override suspend fun getPatient(circleId: String): Result<PatientSummary> =
        apiCall { api.patient(circleId).toModel() }

    override suspend fun getHistory(circleId: String, range: HistoryRange): Result<PatientHistory> =
        apiCall { api.history(circleId, range.name.lowercase(), deviceOffset()).toModel(range) }

    private fun deviceOffset(): String {
        val offset = ZoneId.systemDefault().rules.getOffset(Instant.now()).id
        return if (offset == "Z") "+00:00" else offset
    }
}

class ApiConsentRepository(private val api: ConsentsApi) : ConsentRepository {

    override suspend fun getConsents(circleId: String?): Result<List<ConsentItem>> =
        apiCall { (if (circleId == null) api.own() else api.ofCircle(circleId)).toModel() }

    override suspend fun saveConsents(items: List<ConsentItem>): Result<Unit> =
        apiCall { api.replaceOwn(items.map { it.toDto() }) }.map { }
}

class ApiElderRepository(private val api: ElderApi) : ElderRepository {
    override suspend fun getHome(): Result<ElderHome> = apiCall { api.home().toModel() }
}

class ApiAlertRepository(private val api: AlertsApi) : AlertRepository {
    private val alerts = MutableStateFlow<List<Alert>?>(null)

    fun clear() {
        alerts.value = null
    }

    override fun observeAlerts(): Flow<List<Alert>?> = alerts

    override suspend fun refreshAlerts(): Result<Unit> =
        apiCall { alerts.value = api.alerts().mapNotNull { it.toModel() } }

    override suspend fun getAlert(circleId: String, alertId: String): Result<Alert> =
        apiCall { api.alert(circleId, alertId).toModel() ?: throw IllegalArgumentException("Tipo de alerta desconocido") }

    override suspend fun markSeen(circleId: String, alertId: String): Result<Unit> =
        apiCall { api.markSeen(circleId, alertId) }

    override suspend fun resolve(circleId: String, alertId: String, resolution: AlertResolution): Result<Unit> =
        apiCall { api.resolve(circleId, alertId, ResolveBody(resolution.toWire())) }

    override suspend fun getRules(circleId: String): Result<List<AlertRule>> =
        apiCall { api.rules(circleId).rules.mapNotNull { it.toModel() } }

    override suspend fun saveRules(circleId: String, rules: List<AlertRule>): Result<List<AlertRule>> =
        apiCall {
            api.saveRules(circleId, SaveRulesBody(rules.map { SaveRuleItem(it.type.wire, it.enabled, it.threshold) }))
                .rules.mapNotNull { it.toModel() }
        }
}

class ApiLocationRepository(private val api: LocationApi) : LocationRepository {
    override suspend fun getLocation(circleId: String): Result<PatientLocation?> =
        apiCall { api.latest(circleId).takeIf { it.code() != 204 }?.body()?.toModel() }

    override suspend fun setZone(circleId: String, zone: Zone): Result<Unit> =
        apiCall(mapOf(403 to "Solo el administrador puede cambiar la zona")) {
            api.setZone(circleId, SetZoneBody(zone.latitude, zone.longitude, zone.radiusMeters, zone.label))
            Unit
        }

    override suspend fun clearZone(circleId: String): Result<Unit> =
        apiCall(mapOf(403 to "Solo el administrador puede cambiar la zona")) { api.clearZone(circleId) }

    override suspend fun askForHelp(latitude: Double?, longitude: Double?, accuracyMeters: Int?): Result<Unit> =
        apiCall { api.askForHelp(AskForHelpBody(latitude, longitude, accuracyMeters)); Unit }
}

class ApiPlanRepository(private val api: PlanApi, private val circles: CircleRepository) : PlanRepository {
    private val messages = mapOf(
        402 to "No se pudo confirmar el pago",
        403 to "Solo quien paga la suscripción puede cambiarla",
        409 to "Esta acción ya no está disponible. Actualiza la pantalla",
    )

    private suspend fun <T> change(circleId: String, block: suspend () -> T): Result<Unit> =
        apiCall(messages) { block() }.also { circles.refreshCircle(circleId) }.map { }

    override suspend fun subscribe(circleId: String, purchaseToken: String) = change(circleId) { api.subscribe(circleId, PurchaseBody(purchaseToken)) }

    override suspend fun cancel(circleId: String) = change(circleId) { api.cancel(circleId) }

    override suspend fun takeOver(circleId: String, purchaseToken: String) = change(circleId) { api.takeOver(circleId, PurchaseBody(purchaseToken)) }

    override suspend fun keepMembers(circleId: String, userIds: List<String>) = change(circleId) { api.keepMembers(circleId, KeepMembersBody(userIds)) }
}
