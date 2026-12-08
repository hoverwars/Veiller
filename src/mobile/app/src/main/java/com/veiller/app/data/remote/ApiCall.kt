package com.veiller.app.data.remote

import com.veiller.app.data.repository.AppError
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import java.io.IOException

/** Ejecuta una llamada y traduce los errores a mensajes para el usuario. [messages] sustituye el texto de un código HTTP. */
suspend fun <T> apiCall(messages: Map<Int, String> = emptyMap(), block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpException) {
        Result.failure(AppError(messages[e.code()] ?: defaultMessage(e.code())))
    } catch (e: IOException) {
        Result.failure(AppError("No se pudo conectar con el servidor. Revisa tu conexión"))
    } catch (e: IllegalArgumentException) {
        // Incluye los errores de serialización: la respuesta no tiene la forma esperada.
        Result.failure(AppError("Respuesta inesperada del servidor"))
    }

private fun defaultMessage(code: Int) = when (code) {
    400 -> "Revisa los datos ingresados"
    401 -> "Tu sesión expiró. Vuelve a iniciar sesión"
    403 -> "No tienes permiso para esta acción"
    404 -> "No se encontró la información"
    409 -> "La acción ya no es posible. Actualiza la pantalla"
    429 -> "Demasiados intentos. Inténtalo más tarde"
    else -> "El servidor no está disponible. Inténtalo más tarde"
}
