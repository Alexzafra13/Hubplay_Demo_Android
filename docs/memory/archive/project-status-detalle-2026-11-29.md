# Sesión 2026-11-29 — pulido de TV probado en la Mi TV

Todo instalado por adb y comprobado con capturas en la tele (debug).
Detekt + unitarios en verde. **Sin commitear** al cerrar la sesión.

## Inicio

- **Sin botones en el hero** (Reproducir / Ver detalles fuera): el foco
  nace en el primer rail (Continuar viendo o Lo último en Pelis). El hero
  enseña la tarjeta enfocada. Orden fijo de rails en `homeRailsToShow`
  (`ui/home/HomeRails.kt`), opcionales por perfil en `HomeRailsStore`.
- **Último rail abajo del todo**: antes había un hueco inferior para que el
  último rail subiera hasta el hero y quedaba en medio con negro debajo.
  Ahora `LAST_RAIL_BOTTOM_PAD` (16 dp): el scroll topa con el final de la
  columna y asoma por encima el rail anterior.
- **Fundido del rail cortado arriba** (`Modifier.fadeCutRailOnTop` en
  `HomeScreen.kt`): capa offscreen + `drawRect(DstIn)` con degradado sobre
  el trozo del rail que queda cortado bajo el hero. Calcula el corte con
  `railTops` y el scroll en la fase de dibujo; si un rail empieza justo
  arriba no funde nada (el título del rail con foco nunca se apaga).
- **Volver del menú al rail donde estabas**: con la columna no perezosa
  todos los rails existen, y el de arriba (scrolleado bajo el hero) quedaba
  a la altura del menú: → desde el menú caía en él. Ahora
  `ShellChrome.contentEntry` (lo registra Inicio con `ShellContentEntry`)
  y `NavSidebar` usa `focusProperties.exit` para la dirección derecha.
- **Rails que deslizan**: `BaseRail` hacía `scrollToItem` (salto seco).
  Ahora `animateScrollBy(offset, tween(260, LinearOutSlowInEasing))`: la
  tarjeta enfocada queda anclada a la izquierda; al mantener pulsado cada
  animación cancela la anterior sin tirones (por eso LinearOutSlowIn y no
  FastOutSlowIn: arranca a toda velocidad).
- **Tarjeta**: un solo `focusProgress` (tween 200/160 ms) mueve escala y
  borde blanco (`Modifier.focusBorder`, alpha = progreso). Antes el borde
  aparecía de golpe mientras la tarjeta aún crecía.

## Menú lateral (rendimiento)

- `TvShell` leía las animaciones del scrim/menú en composición y además
  tenía el estado `expanded` en su scope: abrir el menú recomponía la
  pantalla entera (en Inicio: hero, rails, tarjetas). Ahora el scrim y el
  menú van en `ShellSidebarLayer` (dueño del estado) y los alphas se leen
  en `graphicsLayer`.
- `NavSidebar`: el ancho del layout cambia de golpe y solo se anima el
  DIBUJO del fondo (`drawBehind` con el ancho animado); escala de fila en
  `graphicsLayer`; etiquetas con fundido propio en vez de
  `AnimatedVisibility` (recomponía cada frame).
- Medido (debug, abrir/cerrar ×4 desde el rail 2): p50 38 → 24 ms,
  p90 97 → 73 ms. Frames de animación tras el cambio de foco: 18-30 ms con
  ~0,4 ms de recomposición (antes 10-40 ms por frame).

## Reproductor: pantalla de carga

- Estilo "Cine": backdrop con Ken Burns oscurecido, logo grande centrado que
  "respira" (alpha 1 ↔ 0,72) y una línea fina con un destello que la
  recorre (`LoadingShimmerLine`, Canvas, sin recomponer). Sin rueda ni
  texto; "Cargando…" queda como contentDescription.

## Catálogo (Películas, Series, Colecciones)

- **Orden alfabético** (`sort_by=sort_title&sort_order=asc`): antes
  "añadido recientemente". Necesario para el paso rápido por letras.
- **Paso rápido** (`ui/catalog/FastScroll.kt`): mantener ↑/↓ (≥ 2
  repeticiones) activa `FastScrollState`; la rejilla se atenúa (y difumina
  con `BlurEffect` en Android 12+; la Mi TV es 11 → solo atenúa) y en el
  centro sale la letra. La letra es la más repetida en ±4 títulos
  (`dominantLetter`) para que un título mal ordenado no la haga parpadear.
  Las repeticiones se limitan a una cada 60 ms: si la tele no da abasto,
  las teclas se acumulaban y seguía bajando tras soltar.
- **↑/↓ no salen de la rejilla** (`focusProperties.exit` = Cancel): al
  llegar al final de lo cargado ↓ saltaba al menú lateral.
- **Paginación**: solo una página VACÍA marca el final. Con 120 por página
  el servidor devolvía menos (tope de `limit` real < 200 del spec) y la
  app creía que no había más: se paraba en la I.
- **`sort_title` del servidor** no quita artículos ("El Señor…" en la E) y
  tiene títulos fuera de sitio ("Metal Skin Panic", "Ash 01", "Mi mejor
  verano" antes que "1917"; "The Bourne Identity" entre las D). Es del
  backend; la app no reordena (pagina).
- **Colecciones** usa `CatalogScreen` (antes rejilla propia cuya tarjeta
  tenía `onFocusChanged` DESPUÉS de `clickable` y nunca se enteraba del
  foco). Orden por `alphabeticalSortKey`. Se perdió el contador de
  películas de la esquina. Ficha de colección: foco inicial en la primera
  película (antes en el menú).

## Ficha (película / serie)

- Estilo "Cine" (`HeroDetail.kt` → `HeroPanel`): sin carátula, columna
  abajo a la izquierda (58 % del ancho): logo → nota · año · "1 h 55 min" +
  insignias → géneros → sinopsis (3 líneas, "Ver más") → Dirección /
  Reparto → fila de botones (Reproducir con barra de progreso si se
  empezó, Episodios, favorito, visto, editar; la fila puede sobresalir del
  ancho del texto) → enlace de estudio. Entrada escalonada
  (`heroEntrance`, 900 ms, en `graphicsLayer`) y zoom de llegada del
  fondo (1,06 → 1 en 1,4 s). Vista previa del tráiler: se va todo menos
  el logo, que se encoge (ya no viaja la carátula).
- **Insignias técnicas** (`data/MediaBadges.kt`): de `media_streams`
  (añadidos `width`, `height`, `channel_layout` al DTO): 4K / HD, 7.1 /
  5.1 (manda `channel_layout`), Dolby (eac3/ac3/truehd) / DTS, CC si hay
  subtítulos. Pista de audio: la por defecto, si no la de más canales.
- La API no da clasificación por edades ni HDR: no hay insignia. Las
  series no traen director.
- `HeroCtaButton` ya no recibe `focusRequester` (se pasa en `modifier`);
  nuevo `progress`. Géneros fuera de las filas de meta de Detalle y Series
  (van en su línea); `MetaRow(compact)` de Series eliminado.

## Otros

- **Manifest**: `MainActivity` con
  `configChanges="keyboard|keyboardHidden|navigation"`. Conectar/quitar un
  teclado (o el virtual de las pruebas) recreaba la Activity y el foco
  acababa en el menú.
- Quitado un `Log.d` de `fetchItemDetail` (la clase pasaba el límite de
  `LargeClass`).

## Cómo se probó "mantener pulsado" por adb

`input keyevent` no genera repeticiones y `sendevent` a `/dev/input/*` lo
bloquea SELinux. Sí funciona el comando `hid` de Android (CTS) creando un
teclado USB virtual por `/dev/uhid` (el usuario shell está en el grupo
uhid). JSON por líneas, en Android 11 el `register` NECESITA `"bus":"usb"`:

```json
{"id":1,"command":"register","bus":"usb","name":"Test kbd","vid":6353,"pid":11329,"descriptor":[5,1,9,6,161,1,5,7,25,224,41,231,21,0,37,1,117,1,149,8,129,2,149,1,117,8,129,1,149,6,117,8,21,0,37,101,5,7,25,0,41,101,129,0,192]}
{"id":1,"command":"delay","duration":2000}
{"id":1,"command":"report","report":[0,0,81,0,0,0,0,0]}
{"id":1,"command":"delay","duration":4500}
{"id":1,"command":"report","report":[0,0,0,0,0,0,0,0]}
{"id":1,"command":"delay","duration":800}
```

`adb push hold.json /data/local/tmp/` y `adb shell hid /data/local/tmp/hold.json`
(81 = flecha abajo, 82 = arriba). Lanzarlo en segundo plano y hacer
`screencap` durante la pulsación. Con Git Bash: `MSYS_NO_PATHCONV=1` para
las rutas `/data/...` (también en `am profile start`, o perfila en vacío y
se baja un trace viejo).
