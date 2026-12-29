package com.alex.hubplay.data

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import retrofit2.Response
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Path

/** Borrar películas: el servidor las guarda 30 días en su papelera. */
interface TrashSource {
    /** Id de cada película que se borra desde aquí, para quitarla de lo que haya en pantalla. */
    val deleted: SharedFlow<String>

    /** ¿Se puede? Hay que ser administrador y que el servidor tenga papelera. */
    suspend fun available(): Boolean

    suspend fun delete(itemId: String)
}

class TrashRepository(private val api: TrashApi, private val tokenStore: TokenStore) : TrashSource {

    private val _deleted = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val deleted: SharedFlow<String> = _deleted.asSharedFlow()

    // Por (servidor, perfil), como los demás permisos de la ficha.
    @Volatile private var known: Pair<String, Boolean>? = null

    override suspend fun available(): Boolean {
        val auth = tokenStore.authStateFlow.value
        val key = "${auth.serverUrl}|${auth.activeProfileId}"
        known?.takeIf { it.first == key }?.let { return it.second }
        // Solo contesta 200 a un administrador; un servidor sin papelera, 404.
        return api.list().isSuccessful.also { known = key to it }
    }

    override suspend fun delete(itemId: String) {
        api.delete(itemId)
        _deleted.emit(itemId)
    }
}

interface TrashApi {
    @GET("trash")
    suspend fun list(): Response<Unit>

    @DELETE("items/{id}")
    suspend fun delete(@Path("id") itemId: String)
}
