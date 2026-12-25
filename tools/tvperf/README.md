# tvperf — medir en la Mi TV sin adivinar

Scripts usados en la sesión del 2026-09-15 para diagnosticar la ficha.
Todos asumen `adb` en el PATH y la TV en `192.168.1.136:5555` (`D=`).

| Script | Qué hace |
|---|---|
| `dump.sh [focus]` | Vuelca el árbol de accesibilidad (`uiautomator dump`) y lista nodos con texto/desc; con `focus` solo el nodo con foco. Es la única forma fiable de saber en qué pantalla estás y dónde está el foco: `screencap` devuelve frames viejos o blancos mientras hay vídeo por hardware. |
| `fs.py <framestats.txt>` | Desglosa `dumpsys gfxinfo <pkg> framestats` por fases, con el hueco real entre fotogramas y un resumen al final. Lee las columnas por nombre (cambian entre Android 11 y 14). Con `awk '$NF+0 > 20'`, solo los pesados. |
| `fakeserver.py [--delay ms] [--slow ruta=ms]` | Servidor HubPlay de mentira en el puerto 8097 (en el emulador, `http://10.0.2.2:8097`; empareja solo). Apunta cada petición con su hora: sirve para ver repetidas y colas. Con `--video CARPETA` también reproduce (ver abajo). |
| `trace.py <trace.bin>` | Parsea un `atrace --async_stop -z` y lista los tramos más largos del hilo principal (`Recomposer:recompose`, `AndroidOwner:measureAndLayout`, `Compose:onForgotten`…). |
| `arttrace2.py <x.trace> <regex-incluir> [regex-excluir] [n]` | Parsea un perfil de muestreo (`am profile start --sampling 500`) y da tiempo inclusivo por método sin contar recursión. Con `'^com\.alex\.hubplay'` dice qué composables pesan. |

Flujo típico:

```bash
D=192.168.1.136:5555
adb -s $D shell dumpsys gfxinfo com.alex.hubplay.debug reset
adb -s $D shell input keyevent KEYCODE_DPAD_CENTER; sleep 4
adb -s $D shell dumpsys gfxinfo com.alex.hubplay.debug framestats > fs.txt
python tools/tvperf/fs.py fs.txt | awk 'NR==1 || $NF+0 > 20'

# perfil de métodos de una acción concreta (en frío: force-stop antes)
adb -s $D shell am profile start --sampling 500 com.alex.hubplay.debug /data/local/tmp/p.trace
adb -s $D shell input keyevent KEYCODE_DPAD_CENTER; sleep 3
adb -s $D shell am profile stop com.alex.hubplay.debug; sleep 2
adb -s $D pull /data/local/tmp/p.trace p.trace
python tools/tvperf/arttrace2.py p.trace '^com\.alex\.hubplay' '' 30
```

Trampas: `input tap` pone la TV en modo táctil y rompe las pruebas de
foco (usar solo D-pad); si el usuario está usando el mando a la vez las
pantallas cambian solas; en Git Bash usar `MSYS_NO_PATHCONV=1` con rutas
`/sdcard/...`.

Arranque en frío: tras `adb install` el dex no está optimizado y los
primeros arranques tardan 3-4 s más. Antes de medir:

```bash
adb -s $D shell cmd package compile -m speed -f com.alex.hubplay.debug
adb -s $D shell am start -W -n com.alex.hubplay.debug/com.alex.hubplay.MainActivity | grep TotalTime
adb -s $D shell am start -W --start-profiler /data/local/tmp/s.trace --sampling 500 -n com.alex.hubplay.debug/com.alex.hubplay.MainActivity
```

**Teclas seguras**: `source tools/tvperf/tvkeys.sh; launch; k KEYCODE_DPAD_DOWN 1.5`.
`k` solo envía la tecla si HubPlay está en primer plano (si no, avisa y
falla); `launch` arranca la app y espera a que suba. Sin esto, una tecla
puede acabar en Play Store o en un diálogo del sistema.

Vídeo para `fakeserver.py --video CARPETA` (dentro de esa carpeta):

```bash
ffmpeg -f lavfi -i testsrc2=s=640x360:r=12 -f lavfi -i sine=440 -t 8400 -c:v libx264 -preset ultrafast \
  -g 24 -b:v 200k -pix_fmt yuv420p -c:a aac -movflags +faststart movie.mp4
ffmpeg -f lavfi -i testsrc=s=640x360:r=25 -f lavfi -i sine=300 -t 60 -c:v libx264 -preset ultrafast -g 50 \
  -pix_fmt yuv420p -c:a aac -f hls -hls_time 4 -hls_list_size 0 -hls_segment_filename live%02d.ts live.m3u8
```
