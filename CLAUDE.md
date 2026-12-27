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

- AGP 9.4.1 (compila Kotlin ella misma, sin el plugin `kotlin-android`) · Kotlin 2.4.21 · KSP 2.3.16
- Gradle 9.6.1 · JDK 17 (Temurin en CI) · compileSdk 37.1, targetSdk 36
- Compose BOM 2026.12.00 · Media3 1.11.2
- OkHttp 5.5.1 + Retrofit 3.0.0
- Moshi 1.15.2 + KSP codegen · Coil 3.6.3 · kotlinx-coroutines 1.11.0
- detekt 1.23.8 + ktlint-formatting (la 2.x sigue en alpha) · ZXing 3.6.0 · gradle-play-publisher 4.1.2

---

## Comandos habituales

```bash
./gradlew :app:assembleDebug         # APK debug
./gradlew :app:installDebug          # instala en device conectado
./gradlew :app:installTv             # optimizada, para usar en la TV (sustituye a la debug)
./gradlew :app:testDebugUnitTest     # unitarios JVM (src/test/kotlin)
./gradlew :app:detekt                # static analysis (config/detekt.yml)
./gradlew :app:detektBaseline        # regenera baseline tras aceptar findings
./gradlew refreshOpenApiSpec         # actualiza openapi-cached.yaml del backend
./gradlew :app:openApiGenerate       # regenera el cliente Retrofit
./gradlew :app:bundleRelease         # AAB firmado (necesita env vars de release)
```

CI corre en cada push a `main` o `claude/**` y en cada PR a `main`:
`openApiGenerate → detekt → testDebugUnitTest →
capturas Robolectric (-Pscreenshots, tests de UI) → assembleDebug`.

---

## Layout

```
app/src/main/kotlin/com/alex/hubplay/
  HubplayApp.kt              # Application — instala CrashLogger + SingletonImageLoader
  MainActivity.kt            # Single Activity — splash → BrandIntroGate; dispatch para IdleController
  data/                      # Repos, interceptors, DTOs, store
    HttpClients.kt           # clientes OkHttp; JsonCache = caché en disco, SavedThenFresh = pinta y refresca
    LanDiscovery.kt          # mDNS + LanProbe (UDP 41860 + barrido /24) fusionados
    TrailerHost.kt           # estado del único WebView de tráilers (claim/reveal/hide)
  player/                    # HubplayPlayer (Media3 wrapper) + capabilities
  ui/HubplayApp.kt           # raíz: TrailerHostOverlay (capa 0) + NavHost + screensaver + BrandIntro
  ui/components/             # TvShell + NavSidebar (menú lateral común), BrandIntro, TrailerHostOverlay
  ui/nav/                    # AppNav (a dónde va cada cosa) y un *Routes.kt por zona
  ui/home/                   # HomeScreen (hero + rails) y components/ (MediaCard, HomeRail, HomeBackdrop…)
  ui/shared/                 # "Compartido contigo" (federación): sección y ficha
  ui/explore/                # "Explorar": lo online de los add-ons (filas por fuente, ficha)
  ui/                        # resto por feature: login, livetv, catalog, detail, player, …
app/src/main/res/
  values/strings.xml         # es-ES (default locale)
  values-en/strings.xml      # en (mismas claves que values/)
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
- `archive/` — histórico de sesiones (desde mayo de 2026) y audits
  cerrados. Solo para arqueología; no leer al arrancar.

**Leer `docs/memory/project-status.md` al inicio de cada sesión**.

## Entorno Windows (máquina del autor)

- Compilar desde Git Bash con `JAVA_HOME=~/.jdks/jbr-21.0.7` (el JBR
  de Android Studio falla desde Git Bash con "could not open jvm.cfg").
- Validación local antes de subir (CI pasa además las capturas
  Robolectric, ver "Comandos habituales"):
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

Ver `docs/memory/project-status.md → §6 Pendiente`. Lo más
candente para la siguiente sesión:

1. **Probar en la TV lo que está en `main` sin probar**: HubPlay TV,
   Explorar / online y lo de 2026-11-26..28. Qué mirar en cada uno:
   project-status, sección de cada función y §0.
2. **Baseline Profile**: hay uno escrito a mano con comodines
   (`app/src/main/baseline-prof.txt`); generarlo en el aparato con
   Macrobenchmark sigue pendiente (necesita device real).

Descartados explícitamente: MediaSession (Android Auto), Cast.
