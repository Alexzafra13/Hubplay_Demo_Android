package com.alex.hubplay.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

/**
 * Lo que devolvió [fetch] la última vez (si se guardó) y, detrás, lo que
 * devuelve ahora el servidor. Si es lo mismo sale una sola vez, así la
 * pantalla no se repinta para nada. Falla solo si falla el servidor; lo
 * guardado ya habrá salido y quien lo recibe decide si le basta.
 */
fun <R, T> savedThenFresh(saved: R?, fresh: R, fetch: suspend R.() -> T): Flow<T> = flow {
    if (saved != null) {
        attempt { saved.fetch() }.onSuccess { emit(it) }
    }
    emit(fresh.fetch())
}.distinctUntilChanged()

/** `runCatching` que no se traga la cancelación. */
suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
    Result.failure(e)
}
