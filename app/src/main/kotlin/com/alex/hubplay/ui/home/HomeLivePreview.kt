package com.alex.hubplay.ui.home

import androidx.compose.runtime.Immutable
import com.alex.hubplay.data.AuthState
import okhttp3.OkHttpClient

/** Con qué ver un canal de fondo; null en las capturas (sin red). */
@Immutable
internal class HomeLivePreview(val authState: AuthState, val okHttpClient: OkHttpClient)
