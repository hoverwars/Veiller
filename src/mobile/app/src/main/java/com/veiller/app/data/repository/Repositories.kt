package com.veiller.app.data.repository

import com.veiller.app.core.model.Circle
import com.veiller.app.core.model.CirclePreview
import com.veiller.app.core.model.ConsentItem
import com.veiller.app.core.model.ElderHome
import com.veiller.app.core.model.HistoryRange
import com.veiller.app.core.model.InviteCode
import com.veiller.app.core.model.PatientHistory
import com.veiller.app.core.model.PatientSummary
import com.veiller.app.core.model.Role
import com.veiller.app.core.model.Session
import com.veiller.app.core.model.User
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

class AppError(message: String) : Exception(message)
