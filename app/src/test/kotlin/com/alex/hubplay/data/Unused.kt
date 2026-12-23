package com.alex.hubplay.data

import java.lang.reflect.Proxy

/** Implementación de [T] que falla en todo: el fake la delega y solo escribe lo que usa el test. */
internal inline fun <reified T : Any> unused(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
        error("no esperado: ${method.name}")
    } as T
