# HubPlay Android — Contexto de proyecto

> Cliente Android nativo para [HubPlay](https://github.com/Alexzafra13/HubPlay_demo).
> Single-Activity Compose, Media3 ExoPlayer, descubrimiento LAN
> (mDNS + sondeo UDP + barrido de subred), screensaver Jellyfin-style.
> El foco real es **Android TV** (Leanback); móvil/tablet compilan pero
> están sin probar desde junio.
>
> **Leer `docs/memory/project-status.md` al inicio de cada sesión**: es
> corto y tiene el estado, cómo probar en la TV real y lo pendiente.
> El histórico largo de sesiones vive en `docs/memory/archive/`.

---

## Stack pinneado

Versiones en `gradle/libs.versions.toml` con comentarios explicando el porqué. La regla operativa: cuando se sube algo, sube en bloque (AGP + Kotlin + KSP + Retrofit + OkHttp + Compose BOM).

- AGP 8.7.3 · Kotlin 2.0.21 · KSP 2.0.21-1.0.28
- Gradle 8.10.2 · JDK 17 (Temurin en CI)
- Compose BOM 2024.12.01 · Media3 1.5.0
- OkHttp 4.12.0 + Retrofit 2.11.0 (pinneado — 5.x necesita Kotlin 2.2 metadata)
- Moshi 1.15.2 + KSP codegen · Coil 3.0.4 · kotlinx-coroutines 1.9.0
- detekt 1.23.7 + ktlint-formatting · ZXing 3.5.3 · gradle-play-publisher 3.12.1

---

## Comandos habituales

```bash
./gradlew :app:assembleDebug         # APK debug
./gradlew :app:installDebug          # instala en device conectado
./gradlew :app:testDebugUnitTest     # unitarios JVM (src/test/kotlin)
./gradlew :app:detekt                # static analysis (config/detekt.yml)
./gradlew :app:detektBaseline        # regenera baseline tras aceptar findings
./gradlew refreshOpenApiSpec         # actualiza openapi-cached.yaml del backend
./gradlew :app:openApiGenerate       # regenera el cliente Retrofit
./gradlew :app:bundleRelease         # AAB firmado (necesita env vars de release)
```

CI corre en cada push: `openApiGenerate → detekt → testDebugUnitTest →
capturas Robolectric (-Pscreenshots, tests de UI) → assembleDebug`.

---

## Layout

```
app/src/main/kotlin/com/alex/hubplay/
  HubplayApp.kt              # Application — instala CrashLogger + SingletonImageLoader
  MainActivity.kt            # Single Activity — splash → BrandIntroGate; dispatch para IdleController
  data/                      # Repos, interceptors, DTOs, store
    LanDiscovery.kt          # mDNS + LanProbe (UDP 41860 + barrido /24) fusionados
    TrailerHost.kt           # estado del único WebView de tráilers (claim/reveal/hide)
  player/                    # HubplayPlayer (Media3 wrapper) + capabilities
  ui/HubplayApp.kt           # raíz: TrailerHostOverlay (capa 0) + NavHost + screensaver + BrandIntro
  ui/components/             # TvShell + NavSidebar (menú lateral común), BrandIntro, TrailerHostOverlay
  ui/home/                   # HomeScreen (hero + rails) y components/ (MediaCard, HomeRail, HomeBackdrop…)
  ui/shared/                 # "Compartido contigo" (federación): sección y ficha
  ui/explore/                # "Explorar": lo online de los add-ons (filas por fuente, ficha)
  ui/                        # resto por feature: login, livetv, catalog, detail, player, …
app/src/main/res/
  values/strings.xml         # es-ES (default locale)
  values-en/strings.xml      # en (114 keys, parity verificado)
  drawable/                  # brand_mark, brand_wordmark, ic_launcher
config/detekt.yml            # static analysis config (Compose-tuned)
config/detekt-baseline.xml   # findings grandfathered
docs/
  memory/project-status.md   # ESTADO PROYECTO — leer al arrancar sesión
  PLAY_STORE.md              # pasos manuales para publicar
  PRIVACY.md                 # política template
  PLAY_STORE_DATA_SAFETY.md  # cheat-sheet del form de Data Safety
.github/workflows/
  ci.yml                     # build + tests + static analysis
  release.yml                # tag v* → AAB firmado → Play Store internal
```

---

## Memoria de proyecto

Ver `docs/memory/` (versionado en git) para contexto entre sesiones:

- `project-status.md` — **entrypoint**: estado, cómo probar en la TV
  real y el emulador (adb, emparejado, capturas), arquitectura viva,
  decisiones de diseño/rendimiento y pendientes.
- `archive/` — histórico de sesiones (mayo–septiembre 2026) y audits
  cerrados. Solo para arqueología; no leer al arrancar.

**Leer `docs/memory/project-status.md` al inicio de cada sesión**.

## Entorno Windows (máquina del autor)

- Compilar desde Git Bash con `JAVA_HOME=~/.jdks/jbr-21.0.7` (el JBR
  de Android Studio falla desde Git Bash con "could not open jvm.cfg").
- Comando de validación completo (lo que corre CI):
  `JAVA_HOME=~/.jdks/jbr-21.0.7 ./gradlew :app:detekt :app:testDebugUnitTest :app:assembleDebug -q`
- `sed -i 'Na\…'` de Git Bash aplana los saltos de línea al insertar
  varias líneas: para insertar bloques usar el tool Edit o `r fichero`.

---

## Convenciones rápidas

- **DI manual** vía `AppContainer`. No Hilt hasta cruzar ~15 nodos.
- **ViewModels** con `viewModelScope` + StateFlow + factory companion.
- **DTOs** `@JsonClass(generateAdapter = true)`; envueltos en
  `*Response` porque el backend siempre devuelve `{ "data": ... }`.
- **@Immutable** en data classes que cruzan parámetros @Composable —
  Kotlin no infiere estabilidad para `List<String>` y similares.
- **Strings de usuario en `strings.xml`** (Composables). Strings de
  ViewModels todavía hardcoded — refactor distinto.
- **Detekt en modo estricto** — un finding nuevo rompe CI. Si es
  legítimo: arreglar o `./gradlew detektBaseline` y commitear.
- **Tests con `UnconfinedTestDispatcher`** cuando hay launches anidados
  en mutex (ver `ProgressReporterTest`). Inyectar `TimeSource` cuando
  el código lee wall-clock.
- **CI sin wrapper jar** — usa `setup-gradle@v4` con `gradle-version`.

---

## Backlog estratégico

Ver `docs/memory/project-status.md → Backlog priorizado`. Lo más
candente para la siguiente sesión:

1. ~~**Pantalla de reorder canales + hide canales**~~ — HECHO.
2. ~~**"Recientemente visto"** filtro auto en sidebar Live TV~~ — HECHO
   (2026-06-10, server-backed vía `/me/channels/continue-watching`).
3. ~~**"Compartido contigo"** (federación `/me/peers/*`)~~ — HECHO
   2026-11-26 (pestaña, ficha, reproducción, rails, búsqueda).
4. ~~**Vista EPG grid completa**~~ — HECHO 2026-11-28 ("Guía completa"
   en el pie del menú de TV en directo; la portada no cambia).
5. ~~**Tests de Compose UI** en CI~~ — HECHO 2026-11-28 con las capturas
   Robolectric (sin emulador); siguen sin tests instrumentados.
6. **Baseline Profile**: hay uno escrito a mano con comodines
   (`app/src/main/baseline-prof.txt`); generarlo en el aparato con
   Macrobenchmark sigue pendiente (necesita device real).
7. **Desplegar el backend y probar en la TV todo lo de 2026-11-26..28**
   — guía paso a paso en project-status §0.
8. ~~**Commitear el pulido de TV del 2026-11-29**~~ — HECHO (commits
   "1" y "2" en `main`).
9. ~~**Fusionar `claude/awesome-volta-6g6jws`**~~ — HECHO (PR #74).
10. **Explorar / online** (add-ons del servidor, 2026-12-20) en la rama
    `claude/sharp-einstein-w49dz4`: probar en la TV y fusionar. Ver
    project-status → "Explorar".

Descartados explícitamente: MediaSession (Android Auto), Cast.
