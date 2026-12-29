package com.alex.hubplay.ui.player

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * El fotograma de ahora, en miniatura: lo encoge la GPU al copiarlo. Con
 * vídeo protegido, o si la tele no deja, null.
 */
@OptIn(UnstableApi::class)
internal suspend fun PlayerView.frame(): Bitmap? {
    val surface = videoSurfaceView as? SurfaceView ?: return null
    if (!surface.holder.surface.isValid) return null
    val frame = Bitmap.createBitmap(FRAME_WIDTH, FRAME_HEIGHT, Bitmap.Config.ARGB_8888)
    return suspendCancellableCoroutine { waiting ->
        PixelCopy.request(surface, frame, { result ->
            waiting.resume(frame.takeIf { result == PixelCopy.SUCCESS })
        }, Handler(Looper.getMainLooper()))
    }
}

private const val FRAME_WIDTH = 32
private const val FRAME_HEIGHT = 18
