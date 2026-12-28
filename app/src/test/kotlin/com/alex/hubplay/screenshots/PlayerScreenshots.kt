package com.alex.hubplay.screenshots

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.isFocused
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import coil3.compose.AsyncImage
import com.alex.hubplay.data.PlaybackMethod
import com.alex.hubplay.player.PlayerState
import com.alex.hubplay.ui.components.LocalVideoFrame
import com.alex.hubplay.ui.player.PlayerChapter
import com.alex.hubplay.ui.player.PlayerOptionsActions
import com.alex.hubplay.ui.player.PlayerOptionsSheet
import com.alex.hubplay.ui.player.PlayerOptionsState
import com.alex.hubplay.ui.player.ScrubState
import com.alex.hubplay.ui.player.ServerTracks
import com.alex.hubplay.ui.player.SkipKind
import com.alex.hubplay.ui.player.SkipSegment
import com.alex.hubplay.ui.player.SubtitleTrackOption
import com.alex.hubplay.ui.player.TrackSection
import com.alex.hubplay.ui.player.TrackSelectionSheet
import com.alex.hubplay.ui.player.TrickplayInfo
import com.alex.hubplay.ui.player.TrickplaySprite
import com.alex.hubplay.ui.player.TrickplayThumb
import com.alex.hubplay.ui.player.VideoFit
import com.alex.hubplay.ui.player.VodChromeActions
import com.alex.hubplay.ui.player.VodChromeInfo
import com.alex.hubplay.ui.player.VodClock
import com.alex.hubplay.ui.player.VodPlayerLayer
import com.alex.hubplay.ui.player.VodTimeline
import org.junit.After
import org.junit.Test

/** Chrome del reproductor VOD con un fotograma inventado detrás (sin vídeo real). */
class PlayerScreenshots : ScreenshotTest() {

    private val exo by lazy { ExoPlayer.Builder(ApplicationProvider.getApplicationContext()).build() }

    @After
    fun release() = exo.release()

    private val info = VodChromeInfo(
        title = "Código Ámbar",
        subtitle = "T3 · E1 · Fuego cruzado",
        backdropUrl = null,
        logoUrl = FakeArtwork.logo("Código Ámbar"),
        hasNext = true,
        // Intro desde el segundo 0: el reproductor de test está en 0.
        skipSegments = listOf(SkipSegment(SkipKind.Intro, startMs = 0, endMs = 90_000)),
    )

    @androidx.compose.runtime.Composable
    private fun frame() {
        AsyncImage(model = FakeArtwork.still("frame"), contentDescription = null, modifier = Modifier.fillMaxSize())
    }

    @Test
    fun chrome() {
        setTvContent {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                frame()
                VodPlayerLayer(
                    info = info,
                    clock = remember { VodClock(exo) },
                    playerState = PlayerState(isReady = true),
                    preparing = false,
                    actions = VodChromeActions({}, {}, {}),
                )
            }
        }
        settle(1500)
        snap("player_01_chrome_skip")
        press(KEYCODE_BACK, settleMs = 1200)
        snap("player_02_hidden_pill")
    }

    @Test
    fun convertedFromTheMiddle() {
        val clock = VodClock(exo, VodTimeline(offsetMs = 2_400_000, durationMs = 6_000_000, restartable = true))
        setTvContent {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                frame()
                VodPlayerLayer(
                    info = info,
                    playerState = PlayerState(isReady = true),
                    preparing = false,
                    actions = VodChromeActions({}, {}, {}),
                    clock = clock,
                )
            }
        }
        settle(1500)
        snap("player_07_online_resumed")
        press(KEYCODE_DPAD_UP, settleMs = 800)
        snap("player_08_bar_focused")
        // Bajar de la barra vuelve a Play, y la derecha del todo son las opciones.
        press(KEYCODE_DPAD_DOWN, settleMs = 400)
        compose.onNode(isFocused()).assertContentDescriptionEquals("Reproducir")
        press(KEYCODE_DPAD_RIGHT, times = 6, settleMs = 400)
        compose.onNode(isFocused()).assertContentDescriptionEquals("Opciones")
        snap("player_09_options_focused")
    }

    /** Hoja falsa 10×3 de fotogramas numerados (como la del servidor). */
    private fun fakeSprite(): TrickplaySprite {
        val sheet = android.graphics.Bitmap.createBitmap(3200, 540, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(sheet)
        val paint = android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = 64f
            isFakeBoldText = true
        }
        for (i in 0 until 30) {
            val x = (i % 10) * 320f
            val y = (i / 10) * 180f
            val still = android.graphics.Bitmap.createScaledBitmap(FakeArtwork.render(FakeArtwork.still("tp$i")), 320, 180, true)
            canvas.drawBitmap(still, x, y, null)
            canvas.drawText("${i * 10}s", x + 16f, y + 72f, paint)
        }
        // Robolectric no implementa BitmapRegionDecoder: se recorta en memoria.
        return TrickplaySprite(decodeRegion = { r, _ ->
            android.graphics.Bitmap.createBitmap(sheet, r.left, r.top, r.width(), r.height())
        })
    }

    @Test
    fun trickplay() {
        val sprite = fakeSprite()
        val withThumbs = VodChromeInfo(
            title = info.title, subtitle = info.subtitle, backdropUrl = null, logoUrl = info.logoUrl, hasNext = true,
            trickplay = TrickplayInfo("x", intervalMs = 10_000, thumbWidth = 320, thumbHeight = 180, columns = 10, total = 30),
        )
        // Sin vídeo el ExoPlayer de test no tiene duración: la miniatura se
        // monta aparte con una duración de 50 min para ver dónde cae.
        val scrub = ScrubState()
        setTvContent {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                frame()
                VodPlayerLayer(
                    info = withThumbs,
                    clock = remember { VodClock(exo) },
                    playerState = PlayerState(isReady = true, isPlaying = true),
                    preparing = false,
                    actions = VodChromeActions({}, {}, {}),
                    sprite = sprite,
                )
                TrickplayThumb(scrub, withThumbs.trickplay, sprite) { 3_000_000L }
            }
        }
        settle(1500)
        compose.runOnUiThread { scrub.mark(1_150_000L) }
        settle(400)
        snap("player_04_trickplay")
    }

    /** La miniatura que daría el vídeo. */
    private fun video(seed: String) =
        android.graphics.Bitmap.createScaledBitmap(FakeArtwork.render(FakeArtwork.still(seed)), 32, 18, true)

    /** Lista corta sobre la escena más clara posible: tiene que leerse. */
    @Test
    fun subtitles() {
        val white = android.graphics.Bitmap.createBitmap(32, 18, android.graphics.Bitmap.Config.ARGB_8888)
        white.eraseColor(android.graphics.Color.WHITE)
        setTvContent {
            Box(Modifier.fillMaxSize().background(Color.White)) {
                CompositionLocalProvider(LocalVideoFrame provides { white }) {
                    TrackSelectionSheet(
                        player = exo,
                        onDismiss = {},
                        section = TrackSection.Subtitles,
                        server = ServerTracks(
                            subtitles = listOf("Español", "Español (forzados)", "Inglés").mapIndexed { i, name ->
                                SubtitleTrackOption(i, i, name, language = null, isDefault = false, isForced = false, burnIn = false)
                            },
                            selectedSubtitle = 0,
                        ),
                    )
                }
            }
        }
        settle(2500)
        snap("player_10_subtitles_bright")
    }

    @Test
    fun options() {
        setTvContent {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                frame()
                CompositionLocalProvider(LocalVideoFrame provides { video("frame") }) {
                    PlayerOptionsSheet(
                        player = exo,
                        state = PlayerOptionsState(
                            fit = VideoFit.Fit,
                            chapters = listOf(
                                PlayerChapter(0, "Apertura"),
                                PlayerChapter(420_000, "El puerto"),
                                PlayerChapter(1_260_000, null),
                            ),
                            method = PlaybackMethod.DirectStream,
                            hasSubtitles = true,
                            sources = listOf(
                                "Torrentio 1080p · Código Ámbar S03E01 1080p WEB-DL Castellano",
                                "Torrentio 4k HDR · Código Ámbar S03E01 2160p Dual x265",
                                "Comet 720p · Código Ámbar 3x01 HDTV",
                            ),
                            source = 1,
                            qualities = listOf("1080p", "720p", "480p", "360p"),
                            quality = "720p",
                        ),
                        actions = PlayerOptionsActions(onFit = {}, onSubtitles = {}, onSource = {}, onQuality = {}, onDismiss = {}),
                    )
                }
            }
        }
        settle(1500)
        snap("player_03_options")
        focusText("Fuente")
        press(KEYCODE_DPAD_CENTER, settleMs = 600)
        snap("player_06_options_source")
        press(KEYCODE_BACK, settleMs = 600)
        focusText("Velocidad")
        press(KEYCODE_DPAD_CENTER, settleMs = 600)
        snap("player_05_options_speed")
    }
}
