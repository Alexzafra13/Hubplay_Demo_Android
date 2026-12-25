package com.alex.hubplay.ui.livetv

import androidx.compose.runtime.Immutable
import com.alex.hubplay.data.AuthState
import okhttp3.OkHttpClient

/** Con qué ver los canales al ordenarlos; null en las capturas (sin red). */
@Immutable
class ChannelOrderVideo(val authState: AuthState, val okHttpClient: OkHttpClient)
