package com.alex.hubplay.data

/**
 * Glue a server-relative path ("/api/v1/images/file/abc") onto the
 * paired serverUrl. Returns absolute URLs unchanged. Returns null
 * for null input so callers can pass through directly.
 */
internal fun absolutize(path: String?, server: String, width: Int = IMG_W_CARD): String? {
    if (path.isNullOrBlank()) return null
    // Remote artwork (TMDb, IPTV channel logos) — we can't ask those hosts
    // to resize, so pass them through untouched.
    if (path.startsWith("http://") || path.startsWith("https://")) return path
    val cleanPath = if (path.startsWith("/")) path else "/$path"
    // The backend image endpoint serves a cached thumbnail at max width N
    // when given ?w=N (0<N<4096); non-image server paths ignore the param.
    // Big bandwidth + decode win on low-power TV boxes vs the full-res
    // original (a 240dp card no longer pulls a 4K JPEG).
    val sep = if (cleanPath.contains('?')) '&' else '?'
    return "$server$cleanPath${sep}w=$width"
}

// Backend image-endpoint thumbnail widths (px). Sized for a 1080p TV so cheap
// boxes don't download/decode source-resolution artwork into small targets.
// See ImageHandler.ServeFile (?w=N) in the backend.
internal const val IMG_W_CARD     = 400   // portrait cards / logos / people
internal const val IMG_W_BACKDROP = 1280  // full-bleed hero / backdrop

/**
 * Ancho para el salvapantallas: 1080p nativo. Ahí no hay navegación que
 * proteger (la textura grande solo se decodifica una vez por slide) y el
 * Ken-Burns amplía la imagen ~1.1×, así que un 1280 se veía blando.
 */
const val IMG_W_SCREENSAVER = 1920

/**
 * Cambia el `w=` de una URL de imagen del servidor ya absolutizada. Las
 * URLs remotas (TMDb, logos IPTV) o sin `w=` se devuelven tal cual.
 */
fun withImageWidth(url: String, width: Int): String =
    url.replace(Regex("([?&])w=[0-9]+")) { "${it.groupValues[1]}w=$width" }
