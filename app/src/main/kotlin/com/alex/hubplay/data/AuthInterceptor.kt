package com.alex.hubplay.data

import com.alex.hubplay.data.api.AuthApi
import com.alex.hubplay.data.api.dto.RefreshRequest
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import retrofit2.HttpException
import java.io.IOException

/** Los tokens de la sesión, legibles y escribibles al momento desde un hilo de OkHttp. */
interface SessionTokens {
    fun snapshotNow(): AuthState
    fun storeTokensImmediate(access: String, refresh: String)
    fun clearImmediate()
}

/**
 * Pone el Bearer y, ante un 401, renueva la sesión una vez y repite la
 * petición. `synchronized` hace que solo renueve un hilo: los demás esperan
 * y ven el token ya cambiado.
 *
 * La sesión solo se cierra si el servidor RECHAZA la renovación. Si no
 * contesta (reiniciándose, sin red) la petición falla como cualquier corte
 * y la siguiente lo vuelve a intentar: antes, actualizar el servidor con la
 * tele encendida obligaba a emparejarla otra vez.
 *
 * El `runBlocking` envuelve la llamada de renovación, que va por un cliente
 * aparte sin este interceptor (no hay recursión).
 */
class AuthInterceptor(
    private val tokens:     SessionTokens,
    private val refreshApi: AuthApi,
) : Interceptor {

    private val refreshLock = Any()

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        if (SESSIONLESS_PATHS.any { original.url.encodedPath.endsWith(it) }) return chain.proceed(original)

        val access = tokens.snapshotNow().accessToken
        val response = chain.proceed(original.withBearer(access))
        if (response.code != HTTP_UNAUTHORIZED || response.isWrongPin()) return response

        val renewed = try {
            synchronized(refreshLock) { renew(access) }
        } catch (e: IOException) {
            response.close()
            throw e
        } ?: return response

        response.close()
        return chain.proceed(original.withBearer(renewed))
    }

    /** El token con el que repetir la petición que falló con [used]; null = sesión cerrada. */
    private fun renew(used: String?): String? {
        val current = tokens.snapshotNow()
        if (current.accessToken != null && current.accessToken != used) return current.accessToken

        val pair = current.refreshToken?.takeIf { it.isNotBlank() }?.let(::askServer)
        val access = pair?.first
        val refresh = pair?.second
        if (access == null || refresh == null) {
            tokens.clearImmediate()
            return null
        }
        tokens.storeTokensImmediate(access, refresh)
        return access
    }

    /** null = el servidor no la quiere renovar. */
    private fun askServer(refreshToken: String): Pair<String?, String?>? = try {
        val data = runBlocking { refreshApi.refresh(RefreshRequest(refreshToken = refreshToken)) }.data
        data?.accessToken to data?.refreshToken
    } catch (e: HttpException) {
        if (e.code() != HTTP_UNAUTHORIZED && e.code() != HTTP_FORBIDDEN) {
            throw IOException("session refresh failed: HTTP ${e.code()}", e)
        }
        null
    }

    /**
     * Un PIN malo también es un 401, pero con la sesión buena: repetirlo
     * contaba como dos fallos para el bloqueo por intentos del servidor.
     */
    private fun Response.isWrongPin(): Boolean = WRONG_CREDENTIALS in peekBody(ERROR_BODY_MAX).string()

    private fun Request.withBearer(token: String?): Request =
        if (token.isNullOrBlank()) this else newBuilder().header("Authorization", "Bearer $token").build()

    private companion object {
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_FORBIDDEN = 403
        const val WRONG_CREDENTIALS = "INVALID_CREDENTIALS"
        const val ERROR_BODY_MAX = 4096L
        val SESSIONLESS_PATHS = listOf("/auth/login", "/auth/refresh", "/auth/device/start", "/auth/device/poll")
    }
}
