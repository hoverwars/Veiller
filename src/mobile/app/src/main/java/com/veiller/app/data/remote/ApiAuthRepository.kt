package com.veiller.app.data.remote

import com.veiller.app.core.model.Role
import com.veiller.app.core.model.Session
import com.veiller.app.core.model.User
import com.veiller.app.data.repository.AuthRepository
import com.veiller.app.data.session.AuthTokens
import com.veiller.app.data.session.SessionStore
import kotlinx.coroutines.flow.Flow

/** Implementación de [AuthRepository] sobre la API /api/auth (Firebase Auth detrás). */
class ApiAuthRepository(
    private val api: AuthApi,
    private val store: SessionStore,
    /** Se ejecuta antes de cerrar la sesión (p. ej. dar de baja el token de push). */
    private val beforeLogout: suspend () -> Unit = {},
) : AuthRepository {

    override val session: Flow<Session?> = store.session

    override suspend fun register(fullName: String, email: String, password: String, role: Role): Result<User> =
        apiCall(mapOf(409 to "Ya existe una cuenta con este correo")) {
            saveSession(api.register(RegisterBody(fullName.trim(), email.trim(), password, role.wire())))
        }

    override suspend fun login(email: String, password: String): Result<User> =
        apiCall(mapOf(401 to "Correo o contraseña incorrectos")) {
            saveSession(api.login(LoginBody(email.trim(), password)))
        }

    override suspend fun completeOnboarding() {
        // El onboarding se marca localmente aunque el servidor no responda.
        store.setOnboardingCompleted()
        apiCall { api.completeOnboarding() }
    }

    override suspend fun logout() {
        beforeLogout()
        apiCall { api.logout() }
        store.clearSession()
    }

    private suspend fun saveSession(response: AuthResponseDto): User {
        val user = response.user.toUser()
        val expiresAt = System.currentTimeMillis() + response.expiresIn * 1000L
        store.saveSession(user, response.user.onboardingCompleted, AuthTokens(response.idToken, response.refreshToken, expiresAt))
        return user
    }

    private fun UserDto.toUser() = User(id, fullName, email, Role.valueOf(role.uppercase()))

    private fun Role.wire() = name.lowercase()
}
