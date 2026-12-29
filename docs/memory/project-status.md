# Estado del proyecto — HubPlay Android (TV)

> Entrypoint de cada sesión. Corto a propósito. El detalle de cada
> sesión (medidas, por qué de cada decisión) está en `archive/`; los
> últimos volcados son `archive/project-status-detalle-2026-11-28.md` y
> `archive/project-status-detalle-2026-11-29.md`.
> Última actualización: **2026-12-25** (rendimiento, caché y mando; antes, 2026-12-23: HubPlay TV tras la primera prueba en la tele; antes, 2026-12-22: auditoría de la app y HubPlay TV; antes, 2026-12-20: Explorar / online, rama
> `claude/sharp-einstein-w49dz4`; lo anterior es del 2026-12-10 y 2026-11-29). Lo del 2026-11-29/30 ya está commiteado en `main`
> (commits "1" y "2", CI verde).
>
> **¿Vienes a instalar y probar en la TV?** Ve directo a
> "§0. Próxima sesión: instalar por adb y probar".

## Inicio se mueve como Plex (2026-12-29)

- El título es de cada rail (`RailHero`), no de la pantalla: al bajar, el rail que se
  va sube con el suyo y deja el hueco donde aparece el nuevo. Muelle de ~300 ms (Plex: ~320).
- Sin scroll: cada rail es una capa (`travel` en `HomeRailsColumn`) que lee un `Animatable`.
- El fondo espera a que los rails paren (`HomeRailsState.isMoving`).
- Explorar sigue con el título fijo de antes.
- Los `SidePanel` entran y salen con `PanelTransition`.

## Menú ⋮ de la ficha, imágenes y nota de TMDb (2026-12-29)

- En pantalla, lo de todos (reproducir, favorito, visto, estudio); en ⋮
  (`ItemToolsOverlay`), lo de quien tiene permiso: `can_change_artwork` y
  `can_edit_metadata`.
- `ArtworkOverlay` (rejilla): carátula, fondo y logo, guardadas primero. La que se usa no se
  puede borrar (el título se quedaría sin imagen). API en `data/Artwork.kt`.
- La nota lleva el logo de TMDb (`tmdbRating`). En Explorar sigue la estrella: esa
  nota es de IMDb.
- **Borrar película** (`data/Trash.kt`): solo administradores y solo películas. Pregunta
  dos veces con el foco en Cancelar. Va a la papelera del servidor (30 días; se recupera
  desde la web). La opción solo sale si `GET /trash` contesta 200: el servidor tiene que
  llevar la rama `claude/papelera`. Con las carpetas montadas en `:ro` contesta 409.
  Sin probar con un servidor de verdad.
- **Falta en la Mi TV**: cambiar y borrar una imagen de verdad.

## Identificar a pantalla completa (2026-12-29)

- `IdentifyOverlay`: el resultado con el foco se lee arriba y las carátulas van
  debajo (`StageInfo` + `BaseRail`), con el año en cada una. Sin menú lateral ni
  tráiler mientras está abierto; se cierra con Atrás.
- `drawable/tmdb_logo.xml` es el logo oficial (de Wikimedia Commons: la web de TMDb
  no deja descargarlo sin navegador). No cambiarle color ni forma.
- **Falta en la Mi TV**: buscar y aplicar uno de verdad, y lo que tarda en abrirse.

## Panel de opciones con el color de la escena (2026-12-29)

- `SidePanel` flota y es un `GlassPane` con `behind`: cada 2 s se copia un
  fotograma de 32×18 (`PlayerView.frame`, con `PixelCopy`), se difumina y se
  oscurece (`VideoTint`). Si la tele no deja copiarlo, el cristal de Ajustes.
- **Falta en la Mi TV**: que `PixelCopy` funcione con vídeo de verdad, HDR incluido.

## Estudio y persona a pantalla completa (2026-12-29)

- `TitleStage`: la escena de las sagas con una rejilla de ocho por fila debajo.
  Sin botón de volver: basta el del mando.
- Fondo, sinopsis, nota y progreso los manda el servidor desde HubPlay_demo #630;
  con uno anterior sale solo el título y el año, sin imagen.
- **Falta en la Mi TV** con el servidor actualizado.

## Un solo buscador (2026-12-28)

- `SearchScreen` busca a la vez en biblioteca, online, amigos y canales
  (`SearchSources`); cada parte sale según llega y la que falla no estorba.
  Carpeta o globo en la carátula: tuyo u online. Los canales se filtran en la app.
- Teclado propio (`SearchKeyboard`), abajo; se esconde al subir a los resultados.
  Con OK en el campo sale el del sistema, para dictar.
- Explorar no tiene buscador propio: el botón junto al título abre el mismo,
  solo con lo online (`Route.OnlineSearch`).
- **Falta en la Mi TV**: verlo con la biblioteca y las fuentes de verdad.

## Reproductor, botones y sagas de cristal (2026-12-28)

- Reproductor: iconos sueltos desde la esquina izquierda (primero los que mueven
  la película, luego audio, subtítulos y opciones) y el tiempo a la derecha.
  Probado en cápsulas centradas: al usuario no le gusta, ni las píldoras.
- Piezas: `GlassIcon` en un `LensRow` (iconos con la gota), `GlassButton` y
  `HeroGlassButton` (cristal que con foco se enciende sin cambiar de color;
  `primary`, teñido) y `liquidBar` (toda barra de lo visto).
- Saga: `FocusStage`, la misma escena que los episodios. Antes pintaba una capa
  y un degradado a pantalla completa en cada fotograma.
- `/collections/{id}` manda `played` y `position_ticks` fuera de `user_data`.
- **Falta en la Mi TV**: la saga, la barra con un vídeo de verdad (el salto
  estirado) y su fluidez.

## Tráileres enteros y logo en la esquina (2026-12-28)

Se cortaban a los ~42 s en todas partes: YouTube comprueba el navegador y,
con el user agent de escritorio inventado sobre `youtube-nocookie`, dejaba de
mandar vídeo (`ump.spsrejectfailure`). Ahora `youtube.com` y el user agent
propio del WebView. **No volver a disfrazarlo.** Si aun así corta, la página
lo reanuda donde iba (hasta 3 veces); es una red, no el arreglo: una vez
rechazado vuelve a cortar a los ~20 s.
Al acabar, el fondo vuelve en 1,6 s (`TRAILER_END_FADE_MS`) sobre el vídeo
entero, y el sonido baja a la vez; la página avisa 2 s antes del final.
En la vista previa de la ficha el logo baja a la esquina y el velo se quita.

## Episodios a pantalla completa (2026-12-28)

- `SeriesEpisodesPanel` (propias, de amigos y online): el episodio enfocado
  llena el fondo, temporadas en una barra de cristal y episodios en `BaseRail`.
- Se abre en el que toca ver; al volver del reproductor, en el que se abrió.
  Pasar por una temporada ya enseña los suyos.
- `LiquidLens(horizontal = true)` + `LensRow` para pestañas. `glassBar` es el
  cristal sobre fotos: velo y canto, sin refracción (no hay fondo conocido).
- **Falta en la Mi TV**: verlo con fotogramas reales y medir la fluidez.

## Ficha: filas y vuelta atrás (2026-12-28)

- Reparto, saga y "Más como esto" usan `BaseRail`, el de Inicio (antes
  heredaban el scroll vertical de la ficha y avanzaban a saltos).
- Al volver de otra pantalla el foco va a la tarjeta que se abrió
  (`RailReturn`); persona, estudio y saga comparten `PosterGrid`, igual.
- `bakedScrim` guarda sus texturas por `key`: se repintaban en cada pantalla.
- El tráiler se pide 700 ms después de abrir la ficha si no sonaba ya, y el de
  otro título se quita al empezar a cargar.
- **Falta en la Mi TV**: medir abrir otra película y volver. Antes de los dos
  últimos puntos había un fotograma suelto de 300-700 ms. La compilación `tv`
  ya se deja perfilar (`tools/tvperf`).

## Versiones subidas (2026-12-27)

AGP 9, Kotlin 2.4, Compose 1.13, Media3 1.11 y OkHttp 5, todo junto.
Las capturas salen iguales que antes y en el emulador (optimizada, con
`fakeserver.py`) van Inicio, ficha, película con saltos, TV en vivo y buscar.
**Falta en la Mi TV**: fluidez con `:app:installTv`, un MKV con Dolby o DTS,
subtítulos y un tráiler.

## Ajustes nuevos, de cristal (2026-12-27)

A pantalla completa y sin el menú de la app (dos menús a la vez se pisaban):
apartados a la izquierda y sus filas a la derecha (`SettingsScreen`); las
subpantallas comparten `SettingsSubscreen`. Dos piezas para reutilizar:
- `GlassPane` (`ui/components/Glass.kt`): la refracción se calcula una vez,
  fuera del hilo principal, y queda en una textura. Solo sirve sobre
  `AuroraBackground`: deforma esa función de color, no lo que haya detrás.
- `LensColumn` (`LiquidLens.kt`): una sola pastilla de foco que viaja entre
  filas y se estira. El color del texto se lee al dibujar.
  El menú lateral usa la misma: ahí va solo sobre el icono (`lensFocus` +
  `lensShape`) y plegada marca la sección abierta con un cuadrado redondeado. En la Mi TV, moverse por
  el menú pasó de ~10 % a ~4 % de frames con tirón (GPU 16 -> 11 ms).

Medido en la Mi TV: ~4 % de frames con tirón y 9-10 ms de GPU. **Pendiente**:
el parón de ~450 ms al abrir Ajustes la primera vez; falta probar vídeo,
sonido y subtítulos con las versiones nuevas. Siguiente candidato para el
cristal: los botones de la ficha.

A Inicio se vuelve con `popBackStack`, no con `navigate` + `restoreState`:
restauraba lo que había encima y "Inicio" no se movía de Ajustes.

## Rendimiento, caché y mando (2026-12-25)

Medido en la Mi TV y recorrido con el mando en el emulador. **Sin probar a
mano por el usuario.**

- **Lo que frenaba la tele era la GPU, no el código**: Inicio pintaba la
  pantalla 4 veces por fotograma. Reglas para no volver ahí:
  - El fondo lo pone la ventana (`windowBackground` en `themes.xml`), no
    Compose en la raíz.
  - Un degradado a pantalla completa va con `Modifier.bakedScrim`
    (`ui/components/BakedScrim.kt`: varios en una textura pequeña).
  - Un fundido a pantalla completa va con alpha de pintura o
    `CompositingStrategy.ModulateAlpha`; un `graphicsLayer { alpha }` a
    secas abre otra pantalla entera que componer.
  - Para verlo: `adb shell setprop debug.hwui.overdraw show` y relanzar.
- **Arranque**: el splash del sistema es el primer fotograma de
  `BrandIntro` (mismo mando, mismo sitio); se desliza, sale "HubPlay" y se
  funde con Inicio ya cargado. Inicio se carga detrás, una sola vez.
- **Datos: primero lo guardado, luego lo fresco** (`savedThenFresh`,
  `data/SavedThenFresh.kt`). Caché HTTP en disco (`data/JsonCache.kt`): solo
  las rutas de `CACHED_PATHS`, por perfil (`X-HubPlay-Profile` en Vary), y se
  vacía al cerrar sesión. Fichas, búsqueda y reproducción no se guardan.
  Los clientes OkHttp están en `data/HttpClients.kt`; el SSE va aparte.
- **Inicio**: `HomePlan` decide qué filas, `HomeLoader` las trae (las de
  arriba primero) y una fila que falla conserva lo que tenía. Los rails
  apagados no se piden. Al volver tras 10 min se refresca.
- **TV**: las categorías salen de los propios canales (antes, una petición
  por lista, y si fallaba no había TV).
- **Mando**: errores con foco en Reintentar (`ErrorState`), botones blancos
  con el foco (`TvButton`), "Cerrar sesión" y "Cambiar servidor" piden un
  segundo OK (`ConfirmTvButton`), los campos de texto abren el teclado al
  pulsar OK (`EditOnOk`), el menú no suelta el foco por arriba ni por abajo,
  ← en la ficha abre el menú (`leftOpensMenu`). La rejilla, Explorar y
  Ajustes vuelven a la tarjeta o botón del que saliste. "¿Quién está
  viendo?" entra con foco y lo enseña; el PIN entra solo con la 4.ª cifra.
- **Salvapantallas con un canal en vista previa** (`IdleController`,
  `ChannelPreviewPlayer`): espera 10 min en vez de 3 y, al saltar, corta el
  canal y el sonido; al pulsar algo vuelve al mismo.
- **Reordenar canales**, además (2026-12-25): el canal enfocado se ve al
  lado (`ChannelOrderPreview`) y OK abre un teclado para escribir su
  posición (`PositionPad`; con números en el mando, se abre con la cifra).
- **Reordenar canales**: con el mando no se llegaba a ↑ ↓ ni al ojo. La
  búsqueda geométrica no entra en lo que hay DENTRO de lo enfocado: si una
  fila enfocable lleva botones, hay que decirle `right = primerBotón`.
- **PIN malo**: es un 401 (`INVALID_CREDENTIALS`) y `AuthInterceptor` lo
  repetía tras renovar la sesión: contaba doble para el bloqueo por intentos.
- **Código**: ninguna función exenta de `LongMethod`. Navegación en `ui/nav/*Routes.kt`
  con `AppNav`; reproductor en `LiveLayer`/`VodLayer` y `LivePlayback`.
- **Probar sin servidor**: `tools/tvperf/fakeserver.py`; con `--video` también
  se reproduce (película, episodio, canal y online). Recorrido así en el
  emulador; con vídeo de verdad en la tele, pendiente.

## Auditoría de la app (2026-12-22)

En `main` desde el 2026-12-22 (PR #75), **sin probar en la TV**. Lo que
fallaba y ya no:

- **Reproducción directa**: la app comparaba con `direct_play` y el
  servidor manda `DirectPlay`, así que todo iba por HLS. Los valores viven
  en `PlaybackMethod`. Si ExoPlayer no puede con el fichero sigue por HLS
  desde el mismo punto (`onVodPlayerError`), también en HubPlay TV.
- **Sesión**: reiniciar el servidor con la tele encendida obligaba a
  emparejar otra vez. `AuthInterceptor` solo la cierra si el servidor
  rechaza la renovación (401/403).
- **Series**: se abre en la temporada en curso (o la 1, no Especiales);
  los vistos llevan marca y empiezan de cero; al volver del reproductor se
  actualizan la serie y la ficha.
- **Amigos**: los créditos ya no desmarcan lo visto, y la ficha pide su
  item al servidor en vez de buscarlo en la primera página.
- **Inicio**: con el catálogo vacío lo dice, en vez de culpar a la conexión.
- **Vista previa de un canal**: seguía sonando (y ocupando el canal) al
  salir a Inicio de la tele, y a los 8 s abría el reproductor sola.
- **Buscar**: la página siguiente de la búsqueda anterior ya no se mezcla
  con la nueva, y un título repetido entre páginas no cierra la app.
- `HomeRepository` partido: `HomeModels`, `ContentMappers` (del JSON a
  `Content`) y `ServerImages`. Panel de episodios en `SeriesEpisodesPanel`.

**Qué probar en la TV**: un MKV de la biblioteca (Opciones › Información:
"Reproducción directa") y saltar en él; un 4K largo sin cortes; reiniciar el servidor
con la app abierta y seguir sin emparejar; una serie con Especiales; ver
un episodio entero y volver (marca de visto y el siguiente en el botón); en
TV en directo, con la vista previa sonando, pulsar Inicio (se calla) y volver.

**Queda de la auditoría** (funciona, sin prisa): el orden de canales se pierde si
se sale antes de 300 ms; "¿Quién está viendo?" enseña el error técnico;
textos de error de los ViewModels solo en español.

## Lo que la tele sabe reproducir (2026-12-22)

La app lo mandaba en un formato que el servidor no entendía, así que se la
trataba como a un navegador: HEVC se convertía y todo salía en estéreo,
también la biblioteca propia. `ClientCapabilities` usa ya el del servidor
(`video=…; audio=…; container=…; hdr=…; channels=…`) y
`CapabilitiesInterceptor` lo pone también en las listas HLS y en
`/addons/play|streams`. HEVC y AV1 solo se declaran si el aparato llega a
4K. Lo online necesita el backend de la misma fecha; la biblioteca no.

**Qué probar en la TV** (Opciones › Información dice cómo va): un MKV HEVC
y uno HDR de la biblioteca en directo y con buen color; un Dolby y un DTS
con la barra o receptor (y sin él); cambiar de audio; una fuente online 4K;
reanudar una a mitad, saltar muy adelante y muy atrás, y cambiar de fuente.

## Todas las listas de TV en un orden (2026-12-23, sin probar)

La TV en vivo y el zapping piden `GET /me/iptv/channels`: los canales de
todas las listas ya mezclados por el servidor. "Reordenar canales" tiene una
primera pestaña "Todas las listas" cuando hay más de una.
**Necesita el servidor de la misma fecha: actualizarlo antes que la app**
(con uno anterior, la TV en vivo no carga). Probar: mover un canal de Pluto
entre los de la TDT, ver que la lista, la guía y ↑/↓ siguen ese orden, y que
al cambiar de pestaña sale lo recién ordenado.

## La lista de TV: orden, navegación y logos (2026-12-24)

- `LiveTvSession` (en `LiveTvRepository`) une la lista y el reproductor:
  canal puesto, visto y favoritos llegan a la lista mientras espera debajo.
- Recientes: un canal cuenta a los 10 s de verlo, no al pasar por él.
- ↑/↓ en el reproductor se quedan en la sección desde la que se abrió
  (`zapChannels`); desde Inicio o la guía, o si solo tiene uno, todos.
- Se entra en Favoritos (en el último visto, si es uno); del reproductor se
  vuelve al canal que se veía, en la misma sección (`LiveReturn`).
- ← en las categorías va a Favoritos; otra vez ←, al menú.
- Fuera los títulos metidos como canales ("#### CINE ####"); siguen en
  "Reordenar canales". Sin "ES|" (el país del aparato) ni letras voladas en
  las categorías, y las de otros países detrás (`ChannelNames.kt`).
- Logos (`ChannelLogo.kt`): la casilla toma el color de fondo del logo, se
  recortan sus márgenes y los oscuros transparentes van sobre claro; si
  falla la descarga, iniciales. Los del proveedor son de 96×96 y muchos
  vienen ya aplastados: no se puede deshacer (otros son cuadrados de
  verdad); haría falta otra fuente de logos en el servidor. Misma fluidez.
- Probado en la Mi TV: entrada, categorías, ←, zapear en la sección y
  volver, logos. Falta allí: marcar un favorito desde el reproductor.
- Pendiente: elegir y ordenar categorías, y logos mejores: §6, punto 5.

## La lista de TV, sin tirones (2026-12-23)

Medido en la Mi TV con miles de canales, moviéndose con el mando
(fotograma típico por paso / ms de hilo principal por pulsación rápida):

| | debug | optimizada (`tv`) |
|---|---|---|
| antes | 184 / 161 | 14 / 30 |
| ahora | 116 / 146 | 10-12 / 20-26 |

- **Casi todo era la versión debug.** Para usar la app en la tele:
  `:app:installTv` (como la release, con el id y la firma de la debug: no
  hay que emparejar otra vez). No juzgar la fluidez con la debug.
- `LiveTvBoard`: la fila actual va en `CurrentRow` y cada parte lee solo lo
  suyo; al moverse cambian dos filas, no la pantalla. `LiveRows` lleva
  índice. Al ViewModel se le avisa 600 ms después de parar.
- `LiveChannelRow` dibuja fondos y textos en un solo nodo (`drawWithCache`):
  lo caro era crear la fila que entra. El texto va también en `semantics`.
- Saltar de categoría es lo más pesado que queda (peor fotograma, 32 ms).

## La guía de TV, por partes (2026-12-23, sin probar)

La app pedía la guía de todos los canales al entrar, al abrir un canal y
cada 5 minutos (varios MB con miles de canales). Ahora `ChannelGuide` pide
solo la de las filas a la vista y las de al lado (`ShownChannels`), y en el
reproductor la del canal y sus vecinos; vale media hora. Además mandaba
`from=-1`, que el servidor lee como "dentro de una hora": faltaba el
programa actual si acababa antes. Sirve con cualquier versión del servidor.
Probar: entrar en TV en vivo (los canales salen antes que sus programas),
bajar rápido y parar, la guía por horas moviéndose con ↓, y zapear con ↑/↓
mirando que la ficha traiga lo que echan.

## HubPlay TV en la app (2026-12-22)

Canales hechos con la biblioteca del servidor (backend: `internal/hubtv`,
`docs/ARCHITECTURE.md`). En main desde el 2026-12-22; necesita el backend de
`main` del 2026-12-22 (sin él no salen, y ya).

**Tras la primera prueba en la tele (2026-12-23)**, en `main`, **sin
probar**, con el servidor de `main` del mismo día:
- "A continuación" sale la última media hora (`NEXT_MS`; eran 3 min).
- `HubTvCut.kt`: al llegar al final de la franja (en una película, 10 s
  después de empezar los créditos; lo calcula el servidor) funde imagen y
  sonido en 1,5 s y pasa a lo siguiente.
- Tráileres: `TrailerPage.kt` (la página y su script) recibe el tiempo que
  hay y no enseña el que no cabe entero; colgado 6 s, fuera, también en Inicio
  y fichas. Antes se cortaban a medias y quedaba la pantalla gris.
- **Pausa como en el cine** (sin probar): `HubTvGapPlan.next`
  saca lo que viene, estrenos de TMDb y, al final, el tráiler de la película
  que empieza (se le guardan 2:30). Con una pausa corta, solo ese. La
  duración la elige el admin en cada canal y la da el servidor.
- **Conversión compartida** (sin probar): los canales piden el
  vídeo con `shared=1` y quienes ven el mismo usan una sola conversión.
- **Probar**: el corte en los créditos (desde el día siguiente a actualizar el
  servidor), que el aviso no moleste media hora fijo, y un tráiler entero
  hasta la tarjeta y la película, sin gris.

- **Paso 1, hecho**: salen los primeros (0-1, 0-2…) en la lista, la guía y
  el zapping. `HubTvRepository` los da con la forma de los IPTV (id con
  `hubtv:` delante) y `LiveTvRepository` los mezcla. En el reproductor
  `HubTvPlayback` pregunta `/now`, arranca el fichero por donde va, con el
  audio en el idioma de la app, y encadena lo siguiente al acabar.
  No guarda
  progreso ni tiene favoritos; en la lista no hay vista previa en vídeo
  (imagen del programa).
- **Paso 2, hecho**: mismas reglas que la web (`web/src/components/hubtv`).
  Cortinilla (`HubTvIdent.kt`) hasta que haya vídeo: al entrar o zapear,
  sin música y mínimo 1,5 s; entre programas, con el corte de la sintonía
  (`res/raw/hubtv_ident_short.mp3`); si abre una cita ("Cine de noche")
  tras un hueco, los 9 últimos segundos la presentan con la entera.
  `HubTvPlayback` decide cuál toca (`IdentCue`); el vídeo espera en pausa
  detrás. Encadenando, si el programa lleva ≤ 30 s empieza desde el
  principio. `HubTvGraphics.kt`: logo arriba a la izquierda y "A
  continuación" arriba a la derecha (película, última media hora, sin mandos).
  `HubTvGap.kt` + `HubTvGapPlan.kt`: lo que viene, las de más tarde y el
  cartel de la noche.
- **Paso 3, hecho**: tráileres en los huecos. `HubTvGapPlan.next` da
  el orden (igual que `nextGapTurn` en la web); cada tráiler sale una vez,
  si quedan ≥ 90 s y cabe entero. Se usa el `TrailerHost` de la
  app, que pinta **debajo** de las pantallas: en un hueco el reproductor
  va sin fondo y con la vista del vídeo escondida (su superficie lo
  taparía). Si en 8 s no arranca, la tarjeta o lo siguiente.
- **Cortes** (en `main`, sin probar en la TV): `HubTvPlayback` se
  reconecta solo (3 a 30 s); un programa que falla 3 veces seguidas pasa a
  hueco y se reintenta a los 5 min. Con la app detrás (`StopWhileHidden`)
  se para todo: un canal, al volver, sigue por donde vaya (también IPTV);
  una película queda en pausa.
- **Qué probar en la TV**: entrar en 0-1 (empieza a mitad), ↑/↓ entre
  0-1, 0-2 y los IPTV, que al acabar un programa entre el siguiente, un
  hueco, salir y volver, y cuánto tarda en arrancar un fichero que
  convierta. De la cortinilla: que vaya fluida, que la sintonía suene al
  volumen del vídeo y que se corte al zapear. De los huecos: que el
  tráiler se vea (no negro) y con sonido, que se corte al empezar el
  programa o salir, y que el vídeo vuelva bien después. De los cortes:
  Inicio del mando en un canal, en un hueco y en una película (silencio, y
  bien al volver), apagar y encender la tele, y quitar la red un minuto.

## Explorar: lo online de los add-ons (2026-12-20)

El backend tiene desde el 2026-12-12 **fuentes online**: add-ons Stremio
(Cinemeta, Torrentio, TMDb…) en Admin → Fuentes. La web lo enseña en
Descubrir (`/archive`), filas en Inicio y fichas `/online/:type/:id`.
Contrato y detalles: `docs/ARCHITECTURE.md` → `addons` y
`docs/operations/fuentes-online.md` del backend. En la app (rama
`claude/sharp-einstein-w49dz4`, **sin probar en la TV**):

- **Pestaña "Explorar"** (brújula, tras Colecciones): buscador arriba
  (`/addons/search`, 600 ms de espera al teclear) y filas: "Seguir viendo"
  online (`/me/online/continue`, reanuda directo), Tendencias/Nuevos/Lo
  más visto (`/home` rails) y **una fila por lista de cada fuente**
  ("Popular en Netflix · TMDb", catálogos de los add-ons). Las listas
  llegan sin títulos: cada fila pide `/addons/list` al componerse (3 a la
  vez como mucho); vacías o caídas no ocupan sitio; las `paged` tienen
  "Ver todo" (rejilla con páginas). Las `default_hidden` no salen.
- Un título que ya tienes (`source: local`) abre la **ficha local**; si
  no, la **ficha online** (`ui/explore/OnlineDetailScreen.kt`): mismo
  `HeroDetailScaffold` que las propias (tráiler de TMDb, logo, dirección y
  reparto con foto, relacionadas) y, en series, el mismo panel de
  temporadas/episodios. Reproducir reanuda con `/me/online/progress`.
- **Reproductor online** (`ui/player/OnlinePlayback.kt`, ruta
  `online-player/{token}`: la petición va en memoria,
  `OnlineRepository.stage`): pide `/addons/streams`, ordena por idioma de
  la app como la web (`sortCandidates`: idioma → "mul" → sin idioma →
  otro; la release del episodio anterior primero) y prueba
  `/addons/play?lang=&start=` hasta que una arranca. Un fallo del servidor
  (502, 422 WRONG_LANGUAGE…) o de ExoPlayer pasa solo a la siguiente
  desde donde iba; sin ninguna en tu idioma repite con `any_lang` y avisa
  ("puede sonar en otro"). Con remux `start` desplaza el vídeo: el
  progreso suma `offsetSec`. Al salir se para la conversión
  (`DELETE /addons/hls/{key}`). `/addons/play` va por un cliente con 70 s
  de lectura (un torrent tarda hasta ~50 s).
- Progreso: `PUT /me/online/progress` cada ~10 s (el `ProgressReporter`
  de siempre con `OnlineProgressSink`); al acabar un episodio (≥ 90 %)
  "Seguir viendo" pasa al siguiente en 0 con la misma release.
- **Qué probar en la TV**: Explorar carga y el foco nace en la primera
  fila; ↑ llega al buscador y OK abre el teclado; una película online
  arranca (enlace debrid y torrent: el aviso "Probando otra fuente…"
  sale abajo); salir y volver: aparece en "Seguir viendo" y reanuda en el
  punto; serie → Episodios → reproducir, acabar el episodio y ver que
  "Seguir viendo" ofrece el siguiente.
- **Probado en la TV (2026-12-20)**: el catálogo carga; reproducir falla
  porque el SERVIDOR no llega a Torrentio (`/addons/streams` →
  `failed: [{addon: torrentio.strem.fun, reason: tls}]`, bloqueo de
  Cloudflare en España durante el fútbol). La app lo dice ya así en vez de
  "Ninguna fuente tiene este título" (`Outcome.Exhausted.unreachable`).
  Arreglo real: VPN/proxy de salida en el servidor.
- **Rediseño (2026-12-20)**: Explorar como Inicio: backdrop del título
  enfocado + `HeroInfo`, filas de alto fijo (la enfocada sube, también la
  última), buscador en píldora, etiqueta de la fuente junto al título de la
  fila y "Ver todo" como tarjeta final (`RailExtras` en `BaseRail`), filas
  fantasma mientras cargan. El error de carga del reproductor VOD va dentro
  de la pantalla de carga (`VodChromeInfo.loadError`), ya no se solapa.
- **Barra, audio y fuente (2026-12-22, sin probar en la TV)**: `VodClock`
  lleva la barra y los saltos en tiempo de película; un salto fuera de lo
  convertido pide otra conversión (`OnlinePlayback.restart`; varias
  pulsaciones, una petición). El audio se elige en el menú de siempre y
  la fuente en Opciones › Fuente. Al salir también se suelta un torrent
  en directo.
- **Falta**: "Convertir igualmente" (NEEDS_TRANSCODE se salta); filas online en
  Inicio y su orden en Ajustes → Inicio; insignias "En tu biblioteca" /
  "Otro idioma" en la tarjeta (el texto está, la tarjeta no lo pinta);
  descargas a la biblioteca (admin). Capturas: `OnlineScreenshots`.

## Novedades del servidor (2026-12-09)

El backend (`HubPlay_demo`, `main`) cambió desde la última sesión de la app:

- **Episodios de amigos en "Seguir viendo de tus amigos"**: HECHO el
  2026-12-10 en la rama `claude/awesome-volta-6g6jws` (falta fusionar en
  `main`, después de la del backend). La app manda `item` al guardar el
  progreso de un amigo (`PeerProgressSink`; serie heredada en
  `PeersRepository.children`) y pinta esos episodios con la serie de
  título y "T1 · E2" (`EpisodeLabel.kt`). "Seguir viendo" propio lee ya
  el año (`year` en películas, `series_year` en episodios).
  `openapi-cached.yaml` actualizado: el del backend tenía 11 errores de
  estructura que rompían `openApiGenerate`; arreglado allí con un test.
- Keyframes indexados tras cada escaneo: el primer play de un fichero por
  remux ya salta por segmentos exactos.
- Copiar en la web funciona por HTTP; ffmpeg 8.1 (Alpine 3.24) en la
  imagen Docker, sin probar con vídeo real.

Para trabajar en la nube sin Android Studio ver §2 "Sesión en la nube"
(hay que instalar el SDK; el contenedor no lo trae).

## 0. Próxima sesión: instalar por adb y probar

**Lo de 2026-12-26 (servidor en `main`, PR #605-#608; app en `main`), sin
probar en casa.** Actualizar los dos y mirar:
- Registro del servidor, un par de minutos después de arrancar y sin poner
  nada: «velocidad de conversión medida». Si sale menos de 1080p y el equipo
  va sobrado, es que la estimación no vale para esa gráfica
  (`internal/stream/speed.go`).
- Con gráfica: que arranque un canal convertido y algo online (`forced-idr`).
- Un canal 1080i convertido: sin rayas. Un 4K HDR en el navegador: buen color.
- Un canal con la URL mal a propósito: la tele dice el motivo.

Todo está en `main` de los dos repos a 2026-12-22 (servidor: PR #574; app:
PR #75). La app instalada en la tele es la del 2026-11-29 o anterior, así
que casi todo es nuevo allí. Lo prueba el usuario con Claude Code en su PC.

1. **Código al día** en el PC: `git checkout main && git pull` en los dos
   repos (mirar antes `git status`: no perder cambios locales).
2. **Servidor primero** (sin él lo nuevo da 404 o sale vacío):
   - En GitHub Actions de `HubPlay_demo`, el workflow **Docker** de `main`
     en verde: es el que publica `ghcr.io/alexzafra13/hubplay_demo:latest`.
   - En el servidor (`192.168.1.100`, puerto 8097), en la carpeta de su
     compose: `docker compose pull && docker compose up -d`. Migra la BD
     sola, con copia previa.
   - Comprobar `http://192.168.1.100:8097/api/v1/health` y
     `docker logs --since 10m hubplay` sin errores. El primer escaneo
     tarda más de lo normal (pide clasificación y títulos a TMDb).
3. **Instalar la app** (Git Bash, ver CLAUDE.md § Entorno Windows):
   ```bash
   adb connect 192.168.1.136        # si falla: adb disconnect; adb connect …
   JAVA_HOME=~/.jdks/jbr-21.0.7 ./gradlew :app:installTv   # la debug va a tirones
   adb -s 192.168.1.136:5555 shell cmd package compile -m speed -f com.alex.hubplay.debug
   source tools/tvperf/tvkeys.sh && launch
   ```
   La debug es `com.alex.hubplay.debug` (convive con la release). Si dice
   `INSTALL_FAILED_UPDATE_INCOMPATIBLE` es otra firma: preguntar antes de
   desinstalar, porque hay que emparejar de nuevo.
4. **Moverse SOLO con `tools/tvperf/tvkeys.sh`** (`k KEYCODE_DPAD_DOWN`,
   `k KEYCODE_DPAD_CENTER`, `k KEYCODE_BACK`…): comprueba que HubPlay está
   en primer plano antes de mandar la tecla. Lo enfocado, con
   `tools/tvperf/dump.sh focus`; `screencap` sale blanco con vídeo: la
   imagen, el color y el sonido los tiene que mirar el usuario.
5. **Qué probar**, por orden. El detalle está en la sección citada:
   - [ ] **Reproducir la biblioteca** ("Auditoría de la app"): MKV en
     "Reproducción directa", saltar, 4K largo, episodio entero y volver.
     Es lo que más ha cambiado: antes todo pasaba por HLS.
   - [ ] **Sesión**: reiniciar el servidor con la app abierta.
   - [ ] **Formatos** ("Lo que la tele sabe reproducir"): HEVC, HDR, Dolby.
   - [ ] **Vista previa de canales**: Inicio del mando la calla; al volver
     arranca; OK abre el canal sin cortes. Este arreglo no tiene test.
   - [ ] **HubPlay TV**: "A continuación" a la media hora, corte en los
     créditos y tráileres enteros (sección "HubPlay TV en la app").
   - [ ] **Explorar / online**: reproducir, cambiar de fuente, reanudar.
   - [ ] **Buscar**: escribir, bajar y cambiar la búsqueda a media carga.
   - [ ] **De noviembre, sin probar aún**: Opciones → Calidad (720p convierte y
     sigue en el mismo punto; necesita el servidor al día) y Subtítulos;
     cortar la red y reintentar con OK; Guía completa; Dispositivos
     conectados (cerrar otra sesión); Compartido con un amigo (película y
     serie; su servidor también al día); mantener OK en Continuar viendo.
6. **Si algo falla**, guardar la prueba antes de reintentar:
   `adb -s 192.168.1.136:5555 logcat -d -v time > fallo.txt` y
   `docker logs --since 10m hubplay` en el servidor. No subir esos ficheros
   al repo (pueden llevar direcciones y claves). Un cierre de la app sale
   también en Ajustes.
7. **Apuntar aquí** lo probado (marcar la casilla) y lo que falle, con qué
   título y qué decía Opciones › Información; arreglarlo en una rama.
8. **Rendimiento** (opcional): `tools/tvperf/README.md`. El baseline
   profile solo actúa en una release firmada.

Las capturas Robolectric (artefacto `screenshots` de cada run de CI, o
`./gradlew :app:testDebugUnitTest -Pscreenshots --tests '*screenshots*'`)
enseñan cómo debería verse cada pantalla, para comparar con la tele.

## 1. Dónde estamos

- Todo en `main` (2026-11-28), app y backend
  (`Alexzafra13/HubPlay_demo`: federación con DirectPlay, series de
  amigos, estudios, `/me/sessions` sin cookies). CI verde (detekt +
  unitarios + **capturas como tests de UI** + APK). **Ni el backend está
  desplegado en el servidor de la TV ni la app instalada**: ver §0.
- Funciona en la Mi TV real (lo anterior al 2026-11-26): login/emparejado,
  Inicio, catálogo, ficha (película y serie), reproductor VOD con chrome
  propio, TV en directo, buscar, colecciones, salvapantallas, intro,
  Ajustes → Inicio.
- **Hecho y sin probar en la TV** (2026-11-26 a 28): "Compartido contigo"
  completo (también series con temporadas y episodios), liberar sesiones,
  quitar de Continuar viendo, logout real; errores de reproducción con
  reintento y aviso al servidor de canales caídos; tamaño/estilo de
  subtítulos y calidad; dispositivos conectados; rails Porque viste X,
  Recomendados, Colecciones y Canales favoritos; guía completa en rejilla;
  panel de episodios arreglado; baseline profile. Detalle en los archivos.
- **Probado en la Mi TV y ya en `main`** (2026-11-29, commits "1" y "2"): Inicio sin botones
  en el hero, rails en orden fijo y opcionales por perfil, último rail
  abajo con fundido del de arriba, rails que deslizan y tarjetas con foco
  suave; menú lateral más fluido y → vuelve al rail donde estabas; carga
  del reproductor estilo "Cine"; catálogo en orden alfabético con paso
  rápido por letras (mantener ↑/↓); Colecciones con la misma pantalla que
  Películas; ficha nueva estilo "Cine" con insignias 4K/5.1/Dolby/CC,
  dirección y reparto. Detalle en `archive/project-status-detalle-2026-11-29.md`.
- Sin probar: móvil/tablet, release firmada real.

## 2. Cómo se prueba

- **Mi TV**: `adb connect 192.168.1.136` (Android 14 desde diciembre, 960×540 dp). Se cae
  a menudo: `adb disconnect …; adb connect …`; si no hay ping, está
  apagada. Compilar desde Git Bash con `JAVA_HOME=~/.jdks/jbr-21.0.7`:
  `./gradlew :app:detekt :app:testDebugUnitTest :app:assembleDebug -q`.
- **Teclas al mando SOLO con `tools/tvperf/tvkeys.sh`** (`launch`, `k KEY`):
  comprueba que HubPlay está en primer plano. Una tecla suelta ya instaló
  una app de Play Store y escribió en un campo de contraseña de Google.
- **Foco y pantalla**: `tools/tvperf/dump.sh [focus]` (árbol de
  accesibilidad). `screencap` sale blanco o viejo con vídeo por hardware.
  Con el chrome del reproductor, pausar antes de inspeccionar (auto-oculta
  a 4,5 s y cada dump tarda 2-3 s).
- **Rendimiento**: `tools/tvperf/README.md` (framestats por fases, atrace,
  perfil de métodos). Tras `adb install` compilar el dex
  (`cmd package compile -m speed -f com.alex.hubplay.debug`) o el arranque
  mide 3-4 s de más.
- **Mantener pulsada una tecla** (paso rápido): `input keyevent` no repite
  y `sendevent` lo bloquea SELinux. Usar el comando `hid` (teclado USB
  virtual por uhid; en Android 11 el `register` lleva `"bus":"usb"`). JSON
  de ejemplo en el archivo del 2026-11-29. Al conectarse/quitarse el
  teclado cambia la configuración (por eso el `configChanges` del manifest).
- **Git Bash y rutas del aparato**: `MSYS_NO_PATHCONV=1` para `/data/...`
  (`am profile start`, `ls /dev/input`…); sin él la ruta se reescribe y el
  comando falla en silencio. Si la tele entra en salvapantallas,
  `input keyevent KEYCODE_WAKEUP` antes de `launch`.
- Emparejar, servidores, descubrimiento LAN, trampas del box: ver el
  archivo del 2026-09-11.
- **Capturas sin TV ni emulador** (2026-11-26): Robolectric pinta las
  pantallas reales a 960×540 dp (xhdpi) con datos inventados y carátulas
  generadas, y simula el mando (`press(KEYCODE_DPAD_…)`). PNG en
  `app/build/screenshots/`:
  `./gradlew :app:testDebugUnitTest -Pscreenshots --tests '*screenshots*'`
  (sin `-Pscreenshots` no corren: CI igual de rápido). Código en
  `src/test/.../screenshots/` (`ScreenshotTest`, `SampleCatalog`,
  `FakeArtwork`; `press`, `longPress`, `focusText`). Limitaciones: el foco
  INICIAL de cada pantalla no es fiable (lo fija la primera pulsación), ni
  vídeo, ni tráiler, ni rendimiento, y las ventanas `Dialog` quedan en modo
  táctil (otra razón para usar overlays). Detecta crashes de composición
  al desmontar (así salió el de `focusRestorer`). **Corren en CI** (paso
  "Compose UI") y los PNG quedan en el artefacto `screenshots` del run.
- **Sesión en la nube (sin Android Studio)**: SDK con
  `commandlinetools-linux-*` → `sdkmanager "platforms;android-37.1"
  "build-tools;36.0.0"` y `local.properties` con `sdk.dir`; hace falta
  Gradle 9.6 o más (zip de services.gradle.org). Maven Central da 429: init script en `~/.gradle/init.d/` que
  cambia `repo.maven.apache.org` por
  `https://maven-central.storage-download.googleapis.com/maven2/`, y
  `ROBOLECTRIC_REPO_URL` con esa misma URL para las capturas.

## 3. Arquitectura viva (lo que no se deduce del código en 1 min)

- **Raíz** (`ui/HubplayApp.kt`): capa 0 `TrailerHostOverlay` (único
  WebView, se crea al primer tráiler o a los 5 s), NavHost sin crossfade,
  salvapantallas, `BrandIntro`. `TvShell + NavSidebar` arman las pantallas
  de primer nivel; las filas del menú van `fillMaxWidth` (si no, "derecha"
  no salía del menú). **Menú (2026-11-29)**: el estado "desplegado", el
  scrim y el menú viven en `ShellSidebarLayer` (si viven en `TvShell`,
  abrir el menú recompone la pantalla entera); el ancho del layout cambia
  de golpe y solo se anima el dibujo del fondo. → desde el menú va a
  `ShellChrome.contentEntry` si la pantalla lo registra
  (`ShellContentEntry`; Inicio: el rail activo).
- **Inicio** (`ui/home`): hero sin botones (muestra la tarjeta enfocada)
  y debajo una columna con `verticalScroll` (no perezosa): todos los rails
  existen siempre en su sitio, subir/bajar no compone nada y el foco
  siempre encuentra el de al lado. Al entrar, el foco va al primer rail;
  ↑ desde él no hace nada. Orden fijo (`planHome`): Continuar
  viendo (solo si hay algo) → Lo último en Pelis → en Series → otras
  bibliotecas → En directo → opcionales → amigos. Un rail sin items no se
  pinta. Opcionales (A continuación, Tendencias, Porque viste,
  Recomendados, Colecciones, Canales favoritos) apagados por defecto; se
  activan en Ajustes → Inicio y se guardan en la tele por servidor+perfil
  (`HomeRailsStore`). Carátulas a 150 dp de alto y tarjetas 16:9
  (Continuar viendo, canales) a 110 dp: cada rail mide según su tipo
  (`HomeRailConfig.height`) y el scroll suma alturas. El último rail queda abajo
  del todo (`LAST_RAIL_BOTTOM_PAD`) y el rail cortado arriba se funde
  (`fadeAsItLeaves`: alpha por rail, sin capa offscreen). Rails: `animateScrollBy` con `LinearOutSlowIn` (la tarjeta
  enfocada anclada a la izquierda); tarjeta con un solo `focusProgress`
  para escala y borde. Layout de rails: `GET/PUT /me/home/layout` por
  usuario (= por perfil), solo para mostrar/ocultar los principales (el
  orden lo fija la app); `HomeRepository.layoutVersion` hace recargar
  Inicio al guardar desde Ajustes → Inicio.
- **Ficha** (`ui/components/HeroDetail.kt` y `HeroPanel`/`HeroButtons`/`HeroRails`/
  `HeroBackdrop`/`PreviewMode`, Detalle y Series): backdrop +
  tráiler fijos, hero de un viewport y rails con alto mínimo de un viewport.
  Hero estilo "Cine" (2026-11-29, `HeroPanel`): sin carátula, una columna
  abajo a la izquierda (logo, meta + insignias de `data/MediaBadges.kt`,
  géneros, sinopsis, dirección/reparto, fila de botones que puede
  sobresalir, estudio), entrada escalonada (`heroEntrance`) y zoom de
  llegada del fondo, todo en `graphicsLayer`. La meta de cada pantalla NO
  lleva géneros (van en su línea);
  al entrar el foco en los rails la sección se pega arriba con
  `animateScrollTo` (el bring-into-view de Compose no sirve para saltos
  largos). Identificar es un overlay (no `Dialog`); la búsqueda quita
  "(2019)" del título (`identifyQuery`). `ItemMetadataController` lo
  comparten Detail y Series (declarar `tools` antes del `init`).
- **Reproductor VOD** (`ui/player/VodPlayerChrome.kt`): pantalla de carga
  estilo "Cine" (logo centrado que "respira" y línea fina con destello,
  `LoadingShimmerLine`, sobre el backdrop con Ken Burns); chrome en Compose
  (el controlador de Media3 nunca recibía teclas); `PlayerView` sin foco ni
  controlador. Logo arriba a la izquierda, reloj a la derecha, abajo barra
  (← → ±30 s), `pos / dur` y "Termina", botones −30 / play / +30 /
  siguiente / audio / subtítulos. Back se gestiona en `handleKey`. Pistas de audio desde
  `media_streams` de la ficha: elegir una repide `/info?audio=N` y el
  master `?audio=N` en la posición (el backend transcodifica una pista).
- **Subtítulos** (`ui/player/TrackOptions.kt`, 2026-09-16): lista según
  `media_streams`. Texto (SRT…) → `SingleSampleMediaSource` con el WebVTT de
  `/stream/{id}/subtitles/{stream_index}`, mezclado con `MergingMediaSource`
  (el `HlsMediaSource.Factory` ignora `subtitleConfigurations`); se activa
  por `Format.id`, que ExoPlayer prefija con el índice de fuente
  ("1:hubplay-sub-4"). Media3 1.5 exige `experimentalSetLegacyDecodingEnabled`
  en el `TextRenderer` para VTT crudo (`LegacyTextRenderersFactory`); se
  usa SingleSample a propósito porque no descarga nada hasta elegir la pista.
  Imagen (PGS/DVD/ASS) → `?subtitle=N` en el master (el servidor quema).
  El VTT lo extrae ffmpeg leyendo el fichero entero (~40 s en frío en un
  MKV grande): cliente con timeout de 180 s y "warm-up" de la primera pista
  al arrancar para que el backend (con caché desde 2026-09-16) tenga todas
  listas. Apagados al empezar; elección no se arrastra al siguiente episodio.
- **Tráiler**: protocolo real del IFrame API (`infoDelivery` cada ~270 ms,
  fin 2 s antes por tiempo), watchdog lee `host.revealed`, lo que capture
  el bridge JS debe ser un objeto estable.
- **Datos**: Moshi codegen (nada de `KotlinJsonAdapterFactory` propio:
  cargaba kotlin-reflect, 1,1 s de arranque); `NullToEmptyListAdapterFactory`;
  toda lista con `key = { it.id }` deduplica o Compose aborta el proceso.
  `AppContainer`: OkHttp/Retrofit perezosos con `prewarm()` en un hilo
  (el TrustManager propio obliga a leer todas las CA).
- **Federación** (`data/PeersRepository`, `ui/shared/`): todo por
  `/me/peers/…` de NUESTRO servidor (la app nunca ve la URL del amigo).
  `Content.Shared` (kind `MediaKind.Shared`, `peerId`, `remoteKind`) pasa
  por rails, tarjetas (píldora "● Pedro", `LocalSharedBadge`) y
  `HomeActions.play/open`, que deciden canal / amigo / catálogo propio en
  un solo sitio. `PeersRepository.cached()` (LRU) da título y póster a la
  ficha y al reproductor. Series de amigos: `children()` →
  `SharedSeriesState` → mismo `SeriesEpisodesPanel` que las propias. La
  pestaña sale con `SharedAvailability.hasPeers`.
- **Inicio, rails del cliente**: tras el layout del servidor,
  `HomeViewModel.withExtras` añade Porque viste X, Recomendados,
  Colecciones, Canales favoritos y luego los de amigos. El orden final y
  cuáles salen lo decide `homeRailsToShow` (ver Inicio).
- **TV en directo** (`ui/livetv/LiveTvBoard.kt`): estructura copiada de
  Plex a petición del autor (2026-12-23), tras descartar cuatro diseños
  propios: menús pegados, barra + lista + vista previa, y vídeo a pantalla
  completa con una lista (categorías al lado o en línea). Arriba, ficha de
  lo enfocado y su canal en vídeo (desde el 2026-12-25 sigue al foco al
  pararse; antes, solo el abierto con OK). Debajo, bloques en columna (`liveSections`: Todos,
  Favoritos, Recientes y los grupos) y los canales del bloque elegido, con
  "Al aire" y "A continuación". Desde el 2026-12-25, a petición del autor,
  se entra en Todos por el canal 1 y en el orden de "Reordenar canales"
  (antes, una sola lista con todos los bloques seguidos y entrada en
  Favoritos), y no hay guía por horas en rejilla. Diferencias con
  Plex: moverse por las categorías ya lleva la lista (allí hay que dar a
  OK), OK en el logo = favorito y Atrás abre el menú (`menuEntry`).
  El foco es de la fila entera y ←/→ cambian la celda (`LiveColumn`).
  Lo enfocado no se mueve de sitio (`FixedSlotSpec`). `FocusHolder` guarda
  el foco al cargar para que no se abra el menú. La pulsación larga va en
  la lista, no en la fila (al soltar OK se abría el canal vecino).
  Aspecto según una foto de Plex (bloquea `screencap`): el fondo sale de
  los dos tonos de la imagen del programa o el logo (`AmbientHues.kt`),
  con brillos fijos para que el blanco se lea. Es una textura de 96×54
  encima del vídeo, con su hueco en el alfa. Celdas en blanco translúcido,
  y el menú plegado no pinta fondo aquí (`ClearShellRail`). Sin mirar aún
  en la tele: color, bandas y fluidez.
  Recorridos del mando en `LiveTvScreenshots`. Probado en la Mi TV
  (2026-12-23): entrar, categorías, abrir un canal, volver a la misma fila
  y Atrás al menú. Falta allí: favorito con OK en el logo, pulsación
  larga, celda "A continuación" y fluidez al bajar rápido.
- **Catálogo** (`ui/catalog/`: Películas, Series y Colecciones con la
  misma `CatalogScreen`): orden `sort_title` asc (el del servidor; no quita
  artículos y tiene títulos fuera de sitio), páginas de 120 y solo una
  página vacía marca el final (el servidor devuelve menos de lo pedido).
  Paso rápido (`FastScroll.kt`): mantener ↑/↓ atenúa la rejilla (difumina
  en Android 12+) y enseña la letra dominante; limita las repeticiones a
  una cada 60 ms. ↑/↓ no salen de la rejilla (`exit` = Cancel).
- **Manifest**: `MainActivity` con
  `configChanges="keyboard|keyboardHidden|navigation"`: conectar un teclado
  o mando recreaba la Activity y el foco acababa en el menú.
- **Reproductor y servidor** (`data/StreamSessions`, `PlayerRequest`,
  `PlayerDeps`): al salir/pasar de episodio `DELETE /stream/{id}/session`;
  en directo `?v=<viewer>` y baja al zapear (y a los 4 s al salir, para
  que la vista previa herede la sesión). La ruta del reproductor lleva
  `live=true` (sin `/items` + `/info`) o `peer=`. El progreso se escribe
  en el scope de la app (`ProgressReporter` + `ProgressSink`: local o de
  amigo); en `viewModelScope` el último guardado se perdía al salir.
- **Rails sin `focusRestorer`** (`BaseRail` en `HomeRail.kt`): un
  `FocusRequester` por tarjeta y `focusProperties.enter` a la última
  enfocada. `focusRestorer` (Compose 1.7) fija la tarjeta al salir el foco
  y, si desaparece de los datos, la app se cerraba al salir de Inicio. No
  volver a usarlo en listas cuyos items pueden desaparecer.
- **Overlays, no `Dialog`**: Identificar y "¿Quitar de Continuar viendo?"
  (`RemoveFromContinueOverlay`) son overlays con `exit = Cancel`, foco
  inicial en la acción segura, Atrás cierra y el foco vuelve al rail. Una
  ventana nueva costaba 0,5-0,9 s en el TV box. Pulsación larga de OK:
  `Modifier.onLongSelect` en el rail (fase preview, se traga el KeyUp).
- **Baseline profile**: `app/src/main/baseline-prof.txt` escrito a mano
  con comodines (app + OkHttp/Retrofit/Moshi). Solo afecta a release.
- **API < 33**: `URLEncoder.encode(x, "UTF-8")` (la sobrecarga con
  `Charset` no existe en la Mi TV). minSdk 26.
- **Detekt estricto**: `LongMethod` ≤ 80, `LongParameterList` < 8,
  `ReturnCount` ≤ 5, `LargeClass` (`HomeRepositoryImpl` está en el límite),
  `MagicNumber`, `ImportOrdering` (java/javax/kotlin al final; `kotlinx` va
  con el resto), `NoUnusedImports`, sin `;` en una línea. Una entrada del
  baseline se invalida si cambia la firma: actualizarla a mano. Si es legítimo,
  `./gradlew detektBaseline` y commitear.

## 4. Rendimiento (Mi TV, referencia)

- **2026-12-25, versión optimizada** (antes → ahora; GPU mediana por
  fotograma): Inicio 32 → 16 ms; abrir el menú 38 → 18; moverse por el
  menú 57 → 18. Fotogramas tarde (hueco > 25 ms): abrir el menú 34-41 → 10,
  por el menú 45-56 → 8, vertical 6-13 → 3-6. Catálogo: 1 % de tirones.
  Arranque en frío 0,86-1,3 → 0,7-0,8 s. Medir con `fs.py`: el "Janky" de
  gfxinfo cuenta la cola y engaña, y el emulador no sirve para fluidez
  (la misma APK da de 12 a 86 % según la carga del PC).

- Rail con caché caliente: 29 % de frames con tirón en debug, 18 % en
  release. Con tráiler el box va a ~28 fps fijos (GPU): es el suelo.
- Inicio, subir/bajar entre rails (debug, pulsación cada 0,4 s): p95
  61-85 → 38-46 ms, p99 117-150 → 57-69 ms con la columna no perezosa.
  Sigue ~50 % de frames > 16 ms: recomposición del hero al cambiar de
  tarjeta (Inicio recompone 4-5 veces por pulsación: foco, hero, tráiler).
- Menú lateral, abrir/cerrar ×4 desde el rail 2 (debug, 2026-11-29):
  p50 38 → 24 ms, p90 97 → 73 ms; tras el cambio de foco la animación va a
  18-30 ms por frame con ~0 de recomposición. Rail deslizando (debug):
  p50 21 ms, p90 48 ms.
- Arranque en frío con dex compilado: 1,2-1,4 s. Abrir la ficha desde
  Inicio: ~300 ms de UI en caliente, el doble en frío (clases + JIT; solo
  lo arregla un Baseline Profile en release).

## 5. Última sesión (2026-11-29)

Pulido de la app en la tele con el usuario delante: Inicio (hero sin
botones, último rail, fundido, rails y tarjetas), menú lateral fluido y
vuelta al rail, carga del reproductor, catálogo alfabético con paso rápido
por letras, Colecciones unificada con Películas y ficha nueva estilo
"Cine" con insignias técnicas. Todo probado con capturas en la Mi TV;
**sin commitear**. Detalle, medidas y el truco del teclado virtual:
`archive/project-status-detalle-2026-11-29.md`. La anterior (2026-11-26
a 28): `archive/project-status-detalle-2026-11-28.md`.

## 6. Pendiente (orden sugerido)

-1. ~~Commitear lo del 2026-11-29~~ (hecho 2026-11-30, commits "1" y
   "2"; CI verde).
   - Hecho después (2026-11-29 noche, probado en la Mi TV): ficha a la
     altura de Jellyfin — "Termina a las HH:MM", eslogan, Guion, idiomas de
     Audio/Subtítulos, "Desde el principio" al reanudar, "Reanudar h:mm:ss";
     botones estilo cristal (`HeroGlassButton`/`HeroRoundAction` en
     `HeroComponents.kt`: blanco sólido con foco, nombre bajo el icono) y el
     estudio pasa a ser una acción redonda más. Contador "N películas" en
     las carátulas de Colecciones (y del rail de Inicio).
   - 2026-11-30: dirección/guion/reparto/idiomas fuera del hero; "Ver más"
     los despliega EN EL SITIO (`ExpandedHero` + `HeroExpandedInfo.kt`:
     sinopsis entera a la izquierda, ficha técnica en rejilla a la derecha,
     velo más oscuro; Atrás o "Ver menos" pliegan y el foco vuelve). El
     usuario NO quiere panel lateral para esto. En vista previa del tráiler
     Atrás solo despierta la ficha (se tragan KeyDown y KeyUp). Menús del
     reproductor (Opciones, Audio, Subtítulos) en panel lateral propio
     (`SidePanel.kt`, overlay sin `ModalBottomSheet`): lista con el valor
     actual → submenú con check; Atrás vuelve un nivel. Sin probar en la
     tele: el servidor daba 404 en todos los streams ese día.
   - Pendiente de backend: clasificación por edades y HDR en la ficha
     (la API no los da), `sort_title` con títulos fuera de sitio.
   - Ideas de Jellyfin que faltan: fila de escenas/capítulos (la API da
     `chapters` y hay trickplay para las miniaturas), botón de tráiler a
     pantalla completa, elegir versión si hay varios ficheros.

0. **Desplegar el servidor, instalar la app y probar**: §0.
1. Episodios de amigos en "Seguir viendo de tus amigos": backend y web
   hechos (2026-12-09); falta mandar `item` desde la app (ver "Novedades
   del servidor" arriba).
2. Retardo de subtítulos (Media3 no lo da: desplazar cues a mano).
3. ~~Rails del cliente configurables en Ajustes → Inicio~~ (hecho 2026-11-29 en la app: opcionales por perfil guardados en la tele).
4. Baseline profile generado en el aparato (Macrobenchmark) si el de
   comodines se queda corto. Probar en móvil.
5. Servidor, visto desde la app el 2026-12-25 y **revisado en su código el
   mismo día**:
   - ~~`PUT /me/home/layout` sin `key`~~: nada que arreglar. El servidor
     descarta esas secciones desde que existen (`me_home_layout.go`), así que
     no hay perfiles con ellas guardadas; la web ya usa `home.rows`.
   - **Canal Sur RAW (09) con huecos**: apunta al proveedor. 1002 ms son 47
     tramas AAC justas, y el corte en segmentos del servidor, probado con
     vídeo sintético, no pierde audio y deja pasar igual los huecos que ya
     vengan. Sigue igual tras actualizar el servidor (2026-12-26: 16 cortes
     en 45 s). Falta confirmarlo con la URL real:
     `ffprobe -v error -user_agent "VLC/3.0.20 LibVLC/3.0.20" -read_intervals "%+30" -select_streams a:0 -show_entries packet=pts_time -of csv=p=0 "URL" | tr -d , | awk 'NR>1 && $1-p>0.2{print $1-p} {p=$1}'`
     (si salen ~1.00, ya viene así).
   - **Ficheros sin índice** (Batman Begins): era fallo del servidor, no de
     `/info`: por HLS releía la película desde el principio en cada segmento
     de ~6 s. **Arreglado en el `main` del servidor** (PR #603, 2026-12-25; de
     2,7 GB a 34 MB leídos por segmento en una prueba) y **comprobado en la tele** (2026-12-26):
     reanuda en ~2 s, antes ~10, por HLS. Falta probar a saltar.
     `/info` se queda como está: en directo desde el principio va bien y con
     el audio original. Al convertir (calidad, subtítulos quemados) sigue
     lento; `mkvmerge` al fichero lo quita del todo (fuera de Docker: la
     biblioteca va montada en solo lectura).
   - **Números tras ordenar**: funciona; son ~160 KB por guardado. Lo que sí
     cuesta es que fija los 4086 canales y los cambios de orden del admin ya
     no llegan. La ruta "este canal, a esta posición" es una mejora con
     cambios en los dos repos, no un arreglo.
   - **Por qué no se ve un canal** (2026-12-26, sin probar en la tele): el
     servidor manda el motivo en el código del error y la app pone un texto
     para cada uno (`LiveFailure.messageFor`): lista caducada o en uso, canal
     que ya no existe, proveedor que no responde, servidor ocupado. Necesita
     el servidor con la PR #605; con uno anterior sale el
     aviso de siempre. Para probarlo: un canal con la URL mal a propósito.
     Además, un 403 ya no dice "Tu sesión ha caducado" (`friendlyError`).
6. TV en directo, para ver con el servidor (su repo no está en este PC):
   - **Elegir qué categorías salen y en qué orden**, guardado en el servidor
     para que valga en todos los aparatos. Hoy: el orden del servidor con
     las de otros países detrás (`liveSections`).
   - **Logos de canal mejores.** Los del proveedor son de 96×96 y muchos ya
     vienen aplastados; la app no puede deshacerlo (`ChannelLogo.kt` solo
     los encuadra). Mirar otra fuente en `/channels/{id}/logo`, que hoy
     resuelve: subido por el admin → URL del admin → `tvg-logo` de la lista.
     Ya hay un botón en el admin que busca en iptv-org, pero se salta los
     canales que traen logo: bastaría con una opción para sustituirlos
     (`RefreshLogosFromIPTVOrg`).
7. **Modo local, sin servidor** (idea del usuario, 2026-12-26; nada empezado):
   - Entrada: "Usar sin servidor" en `LoginScreen`, y ofrecerlo cuando el
     servidor emparejado no responde.
   - Cómo: una fuente local detrás de `HomeRepository` (ya es interfaz) y de
     `LiveTvRepository` (habría que sacarle una). Lo que llama a `HubplayApi`
     por su cuenta (14 ficheros la nombran) hay que mirarlo uno a uno.
   - **Primer paso, con la tele delante: la prueba del pendrive.** El usuario
     la hará con Claude Code en su PC; de lo que salga depende el resto.
     1. En la rama de la prueba, una pantalla provisional en Ajustes que pida
        el permiso y enseñe qué ve (`READ_MEDIA_VIDEO` desde Android 13,
        `READ_EXTERNAL_STORAGE` antes; en el manifest no hay ninguno).
     2. Probar tres caminos y apuntar cuál va: MediaStore por volumen
        (`MediaStore.getExternalVolumeNames`), las rutas de
        `StorageManager.storageVolumes` leídas como ficheros, y el selector
        de carpetas (`ACTION_OPEN_DOCUMENT_TREE`; mirar antes si la tele
        tiene quien lo abra).
     3. Para cada uno: si salen los MKV y los MP4, si salen los `.srt` (con
        MediaStore puede que no), si se ve el nombre de la carpeta (hace falta
        para las series) y si ExoPlayer lo reproduce y salta bien.
     4. Con pendrive en FAT32, exFAT y NTFS (los ficheros de más de 4 GB no
        caben en FAT32), y quitarlo a mitad de una película.
     5. "Acceso a todos los ficheros" (`MANAGE_EXTERNAL_STORAGE`), solo si lo
        demás falla: Google Play lo limita mucho.
     Para ver lo enchufado por adb: `adb shell sm list-volumes all` y
     `adb shell ls /storage`.
   - Después: (b) IPTV propia: M3U y Xtream con guía, favoritos y recientes;
     (c) pendrive: reproducir y seguir donde ibas; (d) carátulas, series e
     "Identificar" con TMDb (hace falta clave); (e) NAS o PC de la red.
   - Ojo: el manifest principal no permite `http://`, y muchas listas lo son.
   - Sin servidor no hay conversión: lo que la tele no abra, no se ve.
   - Más ideas: escribir la lista desde el móvil con un QR, y pasar vistos y
     favoritos al servidor al emparejar.
   - Descartado: meter el servidor en Go dentro de la tele (34 MB más ffmpeg,
     no compila directo para Android y poca memoria).
8. **C++**: para la fluidez no hace falta (lo que frenaba era la GPU). Donde sí
   ayudaría es la extensión de audio con ffmpeg de Media3, ya hecha: DTS,
   TrueHD y Dolby en teles que no los traen, sin convertir en el servidor.
   Antes, mirar su licencia, lo que pesa y que haya una para Media3 1.11.2.
