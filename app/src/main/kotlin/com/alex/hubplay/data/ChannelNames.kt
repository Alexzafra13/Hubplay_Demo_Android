package com.alex.hubplay.data

import java.util.Locale

/**
 * Sufijos técnicos que arrastran los nombres de canal de las listas M3U
 * y que no aportan nada en una TV: calidad entre paréntesis
 * ("(1080p)", "(HD)", "(FHD)") y etiquetas entre corchetes
 * ("[Geo-blocked]", "[Not 24/7]"). Se quitan solo para MOSTRAR; el
 * nombre crudo sigue en el servidor y en la búsqueda.
 */
private val QUALITY_SUFFIX = Regex("""\s*\((?:\d{3,4}[ip]|[SH]D|FHD|UHD|4K|8K)\)""", RegexOption.IGNORE_CASE)
private val BRACKET_TAG    = Regex("""\s*\[[^\]]*]""")
private val MULTI_SPACE    = Regex("""\s{2,}""")

/** Código delante del nombre: "ES| Cine", "ES: La 1", "|UK| News". */
private val COUNTRY_PREFIX = Regex("""^\|?\s*([A-Z0-9]{2,4})\s*[|:]\s*(?=\S)""")

/** Letras voladas al final ("ᴿᴬᵂ", "ᴴᴰ/", "ᴿᴬᵂ ⁶⁰ᶠ"): la calidad de la lista. */
private val RAISED_TAG =
    Regex("""(?:\s*[\u02B0-\u02B8\u02E0-\u02E4\u1D2C-\u1D6A\u1D9B-\u1DBF\u2070-\u207F\u2C7C\u2C7D]+/?)+$""")

/** Título metido en la lista como si fuera un canal: "#### CINE ####", "=== ES ===". */
private val SEPARATOR = Regex("""^\s*([^\p{L}\p{N}\s])\1{1,}.*\1{2,}\s*$""")

/** País del aparato: su código delante de un nombre sobra. */
internal fun homeCountry(): String = Locale.getDefault().country

internal fun isSeparatorName(raw: String): Boolean = SEPARATOR.matches(raw)

/** Grupo con el código de otro país (o de otra cosa, "8K|"). Sin código cuenta como de aquí. */
internal fun isForeignGroup(raw: String, country: String = homeCountry()): Boolean =
    COUNTRY_PREFIX.find(raw)?.let { it.groupValues[1] != country } ?: false

private fun dropHomePrefix(raw: String, country: String): String =
    if (COUNTRY_PREFIX.find(raw)?.groupValues?.get(1) == country) raw.replaceFirst(COUNTRY_PREFIX, "") else raw

/** "ES| ATRES PLAYER ᴿᴬᵂ" → "ATRES PLAYER". Solo para enseñar: el grupo se identifica por el nombre crudo. */
internal fun cleanGroupName(raw: String, country: String = homeCountry()): String =
    dropHomePrefix(raw.trim(), country).replace(RAISED_TAG, "").trim().ifBlank { raw.trim() }

/** Nombre limpio de cada grupo; los que quedarían iguales conservan las letras voladas. */
internal fun groupLabels(raw: List<String>, country: String = homeCountry()): Map<String, String> {
    val clean = raw.associateWith { cleanGroupName(it, country) }
    val uses = clean.values.groupingBy { it.lowercase(Locale.ROOT) }.eachCount()
    return clean.mapValues { (name, label) ->
        if (uses.getValue(label.lowercase(Locale.ROOT)) > 1) dropHomePrefix(name, country) else label
    }
}

fun cleanChannelName(raw: String, country: String = homeCountry()): String {
    val cleaned = dropHomePrefix(raw.trim(), country)
        .replace(BRACKET_TAG, "")
        .replace(QUALITY_SUFFIX, "")
        .replace(MULTI_SPACE, " ")
        .trim()
    // Si el nombre era SOLO etiquetas, mejor el crudo que un string vacío.
    return cleaned.ifBlank { raw.trim() }
}
