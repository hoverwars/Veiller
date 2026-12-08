package com.veiller.app.data.remote

import com.veiller.app.data.session.AuthTokens
import com.veiller.app.data.session.SessionStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import retrofit2.HttpException
import java.io.IOException

private const val AUTHORIZATION = "Authorization"
private const val REFRESH_MARGIN_MS = 60_000L

/** Rutas que no llevan sesión. */
private val ANONYMOUS_PATHS = listOf("auth/login", "auth/register", "auth/refresh")

/** Entrega el idToken vigente y lo renueva con el refreshToken. */
class TokenProvider(private val store: SessionStore, private val api: AuthApi) {
    private val lock = Mutex()

    suspend fun validToken(): String? {
        val tokens = store.tokens.first() ?: return null
        if (System.currentTimeMillis() < tokens.expiresAtMs - REFRESH_MARGIN_MS) return tokens.idToken
        return renew(tokens.idToken) ?: tokens.idToken
    }

    /** Renueva el token que ya no sirve ([stale]); null si no se pudo. */
    suspend fun renew(stale: String): String? = lock.withLock {
        val current = store.tokens.first() ?: return null
        // Otra petición ya lo renovó mientras esperábamos.
        if (current.idToken != stale) return current.idToken
        try {
            val fresh = api.refresh(RefreshBody(current.refreshToken))
            val expiresAt = System.currentTimeMillis() + fresh.expiresIn * 1000L
            store.saveTokens(AuthTokens(fresh.idToken, fresh.refreshToken, expiresAt))
            fresh.idToken
        } catch (e: HttpException) {
            // Refresh token inválido o revocado: la sesión ya no sirve.
            if (e.code() == 400 || e.code() == 401) store.clearSession()
            null
        } catch (e: IOException) {
            null
        }
    }
}

class AuthInterceptor(private val tokens: TokenProvider) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (ANONYMOUS_PATHS.any { request.url.encodedPath.endsWith(it) }) return chain.proceed(request)
        val token = runBlocking { tokens.validToken() } ?: return chain.proceed(request)
        return chain.proceed(request.withToken(token))
    }
}

/** Ante un 401 renueva el token y reintenta una sola vez. */
class TokenAuthenticator(private val tokens: TokenProvider) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        if (response.priorResponse != null) return null
        val stale = response.request.header(AUTHORIZATION)?.removePrefix("Bearer ") ?: return null
        val fresh = runBlocking { tokens.renew(stale) } ?: return null
        return response.request.withToken(fresh)
    }
}

private fun Request.withToken(token: String) = newBuilder().header(AUTHORIZATION, "Bearer $token").build()
