package com.alex.hubplay.ui.components

/** La página del tráiler: el iframe de YouTube y el script que lo sigue. */
internal const val TRAILER_BASE_URL = "https://hubplay.app"

/** [limitSec]: lo que hay para él; si no cabe entero, no se enseña. */
internal fun trailerHtml(videoKey: String, startAtSec: Long, limitSec: Long?): String {
    val safe = videoKey.replace("\"", "").replace("<", "").replace(">", "")
    val startParam = if (startAtSec > 0) "&start=$startAtSec" else ""
    // youtube.com y con el user agent propio del WebView: YouTube comprueba a
    // los ~40 s que el navegador es de verdad y, con el de escritorio y
    // youtube-nocookie, dejaba de mandar vídeo (`ump.spsrejectfailure`).
    val src =
        "https://www.youtube.com/embed/$safe" +
        "?autoplay=1&mute=1&controls=0" +
        "&modestbranding=1&playsinline=1&rel=0&iv_load_policy=3" +
        "&disablekb=1&showinfo=0&enablejsapi=1" +
        "&origin=$TRAILER_BASE_URL$startParam"
    return """
        <!DOCTYPE html>
        <html><head><meta name="viewport" content="width=1920">
        <style>
          html,body{margin:0;padding:0;background:#000;overflow:hidden;height:100%;width:100%}
          .wrap{position:absolute;top:0;left:0;right:0;bottom:0;overflow:hidden}
          iframe{position:absolute;top:-4%;left:-4%;width:108%;height:108%;border:0;pointer-events:none}
        </style>
        </head><body>
          <div class="wrap">
            <iframe id="yt" src="$src"
              allow="autoplay; encrypted-media; picture-in-picture"
              referrerpolicy="strict-origin-when-cross-origin"
              allowfullscreen></iframe>
          </div>
          <script>window.trailerKey = "$safe"; window.trailerLimitSec = ${limitSec ?: "null"};</script>
          <script>$TRAILER_SCRIPT</script>
        </body></html>
    """.trimIndent()
}

private const val TRAILER_SCRIPT = """
(function(){
  var f = document.getElementById('yt');
  // Protocolo real del IFrame API (verificado en la Mi TV con
  // logcat, 2026-09-12): tras `listening`, YouTube manda
  // `infoDelivery` cada ~270 ms con `info.currentTime` y la
  // duración en `info.progressState.duration`; los cambios de
  // estado llegan como `infoDelivery` con `info.playerState`
  // (y ahí sí `info.duration`). No hay evento `onStateChange`
  // separado ni respuestas numéricas a getCurrentTime/getDuration.
  //
  // Fin del tráiler: fundido ANTICIPADO a END_LEAD_SEC del final
  // (graceful: el vídeo sigue pintando su último segundo mientras
  // el backdrop vuelve). Redes de seguridad: playerState=0 (ENDED)
  // y atasco por reloj de pared. Tras `ended` se ignora TODO:
  // el mensaje de ENDED trae currentTime=duration y antes volvía
  // a revelar el WebView justo con la end-screen de YouTube
  // (el "frame con el botón de replay").
  var END_LEAD_SEC = 2;
  var STALL_MS     = 6000;
  var MAX_RESUMES  = 3;
  var LIMIT_SEC    = window.trailerLimitSec;
  var loadedAt     = Date.now();
  var duration      = 0;
  var lastTime      = -1;
  var lastAdvanceAt = 0;
  var ended         = false;
  var primed        = false;
  var lastState     = -1;
  var resumes       = 0;
  var captionsOff   = 0;
  function parse(d){ try { return (typeof d==='string')?JSON.parse(d):d; } catch(e){ return null; } }
  function send(cmd, args){
    if (f.contentWindow) {
      f.contentWindow.postMessage(JSON.stringify({event:'command',func:cmd,args:args||''}), '*');
    }
  }
  // Sin subtítulos automáticos: el tráiler es fondo ambiental.
  // unloadModule es la única vía fiable (cc_load_policy solo sabe
  // forzarlos a ON).
  function noCaptions(){
    send('unloadModule', ['captions']);
    send('unloadModule', ['cc']);
  }
  // El sonido se va con la imagen.
  function fadeSound(){
    var volume = 80;
    var step = setInterval(function(){
      volume -= 8;
      send('setVolume', [Math.max(volume, 0)]);
      if (volume <= 0) clearInterval(step);
    }, 160);
  }
  function fireEnded(graceful){
    if (ended) return;
    ended = true;
    window.trailerOver = true;
    // Sin su final a la vista, que tampoco siga sonando debajo.
    if (!graceful) send('pauseVideo');
    if (graceful) fadeSound();
    TrailerBridge.onEnded(!!graceful);
  }
  window.addEventListener('message', function(e){
    if (ended) return;
    var d = parse(e.data); if (!d) return;
    // El módulo de subtítulos acaba de cargar: fuera antes de que pinte nada.
    if (d.event === 'apiInfoDelivery' && d.info && d.info.captions && captionsOff < 4) {
      captionsOff++;
      noCaptions();
    }
    if (d.event !== 'infoDelivery' || !d.info) return;
    var info  = d.info;
    var state = (typeof info.playerState === 'number') ? info.playerState : null;
    if (state !== null) lastState = state;
    if (state === 0) { fireEnded(false); return; }
    // Vuelve a "sin empezar" a mitad: YouTube ha cortado el envío.
    // Se pide otra vez desde donde iba en vez de quitarlo.
    if (state === -1 && lastTime > 1 && resumes < MAX_RESUMES) {
      resumes++;
      lastAdvanceAt = Date.now();
      console.warn('trailer: resume ' + resumes + ' at ' + lastTime);
      send('loadVideoById', [window.trailerKey, lastTime]);
      return;
    }
    if (typeof info.duration === 'number' && info.duration > 0) {
      duration = info.duration;
    } else if (info.progressState && info.progressState.duration > 0) {
      duration = info.progressState.duration;
    }
    // Con un tiempo contado (hueco de HubPlay TV) se espera a
    // saber cuánto dura antes de darle sonido e imagen.
    if (LIMIT_SEC !== null && !primed) {
      if (duration === 0) return;
      if (duration > LIMIT_SEC - (Date.now() - loadedAt) / 1000) { fireEnded(false); return; }
    }
    if (lastState === 1 && !primed) {
      primed = true;
      // Audio: el iframe arranca muted (mute=1 obligatorio para
      // autoplay en WebView). Al primer PLAYING, unmute + 80 %.
      send('unMute');
      send('setVolume', [80]);
    }
    if (state === 1) noCaptions();
    if (typeof info.currentTime !== 'number') return;
    var t = info.currentTime;
    if (duration > 0 && t >= duration - END_LEAD_SEC) { fireEnded(true); return; }
    // GATE del reveal: solo reportTime con currentTime>0.1. Con
    // PLAYING el primer frame aún no está pintado (decode+GPU en
    // el TV box); esperar progreso real garantiza que la
    // transición backdrop→trailer descubre vídeo, no negro.
    if (t > 0.1) TrailerBridge.reportTime(t);
    if (t > lastTime + 0.05) {
      lastTime = t;
      lastAdvanceAt = Date.now();
    }
  });
  // Colgado: con el reloj y no con los mensajes, que cargando o
  // en pausa dejan de llegar y se quedaba la pantalla gris. La
  // pausa de la app (JS_PAUSE) no cuenta.
  setInterval(function(){
    if (window.trailerHeld) { lastAdvanceAt = 0; return; }
    if (lastAdvanceAt > 0 && Date.now() - lastAdvanceAt > STALL_MS) fireEnded(false);
  }, 1000);
  f.addEventListener('load', function(){
    f.contentWindow.postMessage('{"event":"listening"}', '*');
  });
})();
"""

internal const val JS_PLAY = """
    (function() { window.trailerHeld = false; var f = document.getElementById('yt'); if (!window.trailerOver && f && f.contentWindow) f.contentWindow.postMessage('{"event":"command","func":"playVideo","args":""}', '*'); })();
"""
internal const val JS_PAUSE = """
    (function() { window.trailerHeld = true; var f = document.getElementById('yt'); if (f && f.contentWindow) f.contentWindow.postMessage('{"event":"command","func":"pauseVideo","args":""}', '*'); })();
"""
