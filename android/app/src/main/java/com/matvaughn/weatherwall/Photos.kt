package com.matvaughn.weatherwall

import android.content.res.AssetManager

/** One bundled view: assets/photos/<bucket>__<scene>__<name>/ */
data class PhotoInfo(val bucket: String, val scene: String, val name: String) {
    val dir get() = "photos/$name"
}

/** The bundled photo library (shared with the desktop wallpaper), read from the APK's assets. */
class PhotoLibrary(private val assets: AssetManager) {
    val photos: List<PhotoInfo> = (assets.list("photos") ?: emptyArray())
        .filter { !it.contains('.') }
        .sorted()                                    // same order as the desktop's folder listing
        .mapNotNull { name ->
            val parts = name.split("__")
            if (parts.size < 2) null
            else PhotoInfo(parts[0], if (parts.size >= 3) parts[1] else "wild", name)
        }

    /** Town views with open sky (tools/skyline.py), used on fireworks nights. */
    val fireworksViews: Set<String> = readArray("photos/FireworksViews.qml", Regex("\"([^\"]+)\"")).toSet()

    /** Where the open sky ends in each column of a photo, top = 0. */
    fun skyline(p: PhotoInfo): FloatArray? =
        readArray("${p.dir}/Skyline.qml", Regex("-?[0-9]*\\.?[0-9]+(?:e-?[0-9]+)?"), afterBracket = true)
            .mapNotNull { it.toFloatOrNull() }.toFloatArray().takeIf { it.isNotEmpty() }

    fun has(path: String): Boolean = try { assets.open(path).close(); true } catch (e: Exception) { false }

    private fun readArray(path: String, item: Regex, afterBracket: Boolean = false): List<String> = try {
        val text = assets.open(path).bufferedReader().use { it.readText() }
        val a = text.indexOf('['); val b = text.lastIndexOf(']')
        if (a < 0 || b < a) emptyList()
        else item.findAll(text.substring(a + 1, b)).map { if (afterBracket) it.value else it.groupValues[1] }.toList()
    } catch (e: Exception) { emptyList() }

    companion object {
        val nightBuckets = listOf("clear_night", "snow_night", "rain_night", "christmas", "custom_night")
        val snowyBuckets = listOf("snow_day", "snow_night", "christmas", "dusk_winter")
        val duskBuckets = listOf("dusk", "dusk_winter")
        val sunnyBuckets = listOf("clear_day", "autumn", "dusk", "dusk_winter", "snow_day", "custom")
    }
}

/**
 * The QML's FNV-style hash, reproduced exactly — including JavaScript's
 * rounding (`^` gives a signed 32-bit int, the multiply is a double, `>>> 0`
 * wraps it) — so the phone picks the same view as the desktop for a given day.
 */
fun fnv(key: String): Long {
    var h = 2166136261L
    for (ch in key) {
        val x = (h xor ch.code.toLong()).toInt().toDouble()
        var p = (x * 16777619.0) % 4294967296.0
        if (p < 0) p += 4294967296.0
        h = p.toLong()
    }
    return h
}
