package com.matvaughn.weatherwall

import java.util.Calendar
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Small vector type for the scene parameters. */
data class V3(val x: Float, val y: Float, val z: Float) {
    operator fun times(k: Float) = V3(x * k, y * k, z * k)
    companion object {
        val ZERO = V3(0f, 0f, 0f)
        fun of(a: DoubleArray, gain: Double = 1.0) = V3((a[0] * gain).toFloat(), (a[1] * gain).toFloat(), (a[2] * gain).toFloat())
    }
}

fun clamp01(x: Double) = max(0.0, min(1.0, x))
fun smooth(a: Double, b: Double, x: Double): Double { val t = clamp01((x - a) / (b - a)); return t * t * (3 - 2 * t) }

/** Sun, moon and sky colour — a straight port of the same code in main.qml. */
object Astro {
    private const val RAD = PI / 180

    class Solar(val elev: Double, val az: Double)

    /** Low-precision solar position: elevation and azimuth from due south, + toward the west (radians). */
    fun solar(timeMs: Long, lat: Double, lon: Double): Solar {
        val d = timeMs / 86400000.0 - 10957.5
        val g = (357.529 + 0.98560028 * d) * RAD
        val q = 280.459 + 0.98564736 * d
        val l = (q + 1.915 * sin(g) + 0.020 * sin(2 * g)) * RAD
        val e = (23.439 - 0.00000036 * d) * RAD
        val ra = atan2(cos(e) * sin(l), cos(l))
        val dec = asin(sin(e) * sin(l))
        val gmst = ((18.697374558 + 24.06570982441908 * d) % 24 + 24) % 24
        val h = (gmst * 15 + lon) * RAD - ra
        val la = lat * RAD
        val elev = asin(sin(la) * sin(dec) + cos(la) * cos(dec) * cos(h))
        val az = atan2(sin(h), cos(h) * sin(la) - tan(dec) * cos(la))
        return Solar(elev, az)
    }

    /** Screen direction for a sky object (camera faces south, ±50°, elevation capped). */
    fun skyDir(elev: Double, az: Double): V3 {
        val e = min(elev, 38 * RAD)
        val a = az * 0.62
        return V3((sin(a) * cos(e)).toFloat(), sin(e).toFloat(), (cos(a) * cos(e)).toFloat())
    }

    fun moonPhase(timeMs: Long): Double {
        val ref = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            clear(); set(2000, 0, 6, 18, 14)
        }.timeInMillis
        val days = (timeMs - ref) / 86400000.0
        return ((days / 29.530588853) % 1 + 1) % 1
    }

    fun moonDir(cal: Calendar, nightness: Double): V3 {
        if (nightness <= 0.05) return V3(0f, -1f, 0f)
        val h = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0
        val p = clamp01(((h + 24 - 17) % 24) / 14)
        val elev = (6 + 30 * sin(PI * p)) * RAD
        return skyDir(elev, (-0.8 + 1.6 * p) * 0.9)
    }

    // ── Sky colours for lighting (CPU copy of sky.frag) ──
    private fun rsi(o: DoubleArray, d: DoubleArray, sr: Double): DoubleArray {
        val b = 2 * (o[0] * d[0] + o[1] * d[1] + o[2] * d[2])
        val c = o[0] * o[0] + o[1] * o[1] + o[2] * o[2] - sr * sr
        val disc = b * b - 4 * c
        if (disc < 0) return doubleArrayOf(1e5, -1e5)
        return doubleArrayOf((-b - sqrt(disc)) / 2, (-b + sqrt(disc)) / 2)
    }

    private fun len3(a: Double, b: Double, c: Double) = sqrt(a * a + b * b + c * c)

    fun atmosphere(r: DoubleArray, s: DoubleArray, isteps: Int, jsteps: Int): DoubleArray {
        val r0 = doubleArrayOf(0.0, 6372e3, 0.0); val rp = 6371e3; val ra = 6471e3
        val kR = doubleArrayOf(5.5e-6, 13.0e-6, 22.4e-6); val kM = 21e-6; val shR = 8e3; val shM = 1.2e3; val g = 0.758
        val p = rsi(r0, r, ra)
        if (p[0] > p[1]) return doubleArrayOf(0.0, 0.0, 0.0)
        p[1] = min(p[1], rsi(r0, r, rp)[0])
        val st = (p[1] - p[0]) / isteps
        var t = 0.0; var odR = 0.0; var odM = 0.0
        val tR = DoubleArray(3); val tM = DoubleArray(3)
        val mu = r[0] * s[0] + r[1] * s[1] + r[2] * s[2]; val gg = g * g
        val pR = 3 / (16 * PI) * (1 + mu * mu)
        val pM = 3 / (8 * PI) * ((1 - gg) * (mu * mu + 1)) / ((1 + gg - 2 * mu * g).pow(1.5) * (2 + gg))
        for (i in 0 until isteps) {
            val pos = doubleArrayOf(r0[0] + r[0] * (t + st / 2), r0[1] + r[1] * (t + st / 2), r0[2] + r[2] * (t + st / 2))
            val hgt = len3(pos[0], pos[1], pos[2]) - rp
            val dR = exp(-hgt / shR) * st; val dM = exp(-hgt / shM) * st
            odR += dR; odM += dM
            val js = rsi(pos, s, ra)[1] / jsteps
            var jt = 0.0; var jR = 0.0; var jM = 0.0
            for (j in 0 until jsteps) {
                val jh = len3(pos[0] + s[0] * (jt + js / 2), pos[1] + s[1] * (jt + js / 2), pos[2] + s[2] * (jt + js / 2)) - rp
                jR += exp(-jh / shR) * js; jM += exp(-jh / shM) * js
                jt += js
            }
            for (c in 0 until 3) {
                val at = exp(-(kM * (odM + jM) + kR[c] * (odR + jR)))
                tR[c] += dR * at; tM[c] += dM * at
            }
            t += st
        }
        return DoubleArray(3) { c -> 1 - exp(-22 * (pR * kR[c] * tR[c] + pM * kM * tM[c])) }
    }

    fun sunTransmittance(s: DoubleArray): DoubleArray {
        val r0y = 6372e3; val rp = 6371e3; val ra = 6471e3; val steps = 16
        val b = 2 * r0y * s[1]; val c = r0y * r0y - ra * ra
        val far = (-b + sqrt(b * b - 4 * c)) / 2; val st = far / steps
        var odR = 0.0; var odM = 0.0
        for (i in 0 until steps) {
            val tt = st * (i + 0.5)
            val hgt = len3(s[0] * tt, r0y + s[1] * tt, s[2] * tt) - rp
            if (hgt < 0) return doubleArrayOf(0.0, 0.0, 0.0)
            odR += exp(-hgt / 8e3) * st; odM += exp(-hgt / 1.2e3) * st
        }
        val kR = doubleArrayOf(5.5e-6, 13.0e-6, 22.4e-6)
        return DoubleArray(3) { exp(-(kR[it] * odR + 21e-6 * 1.1 * odM)) }
    }

    class SkyColours(val zen: V3, val hor: V3, val sun: V3)

    fun skyColours(sun: V3): SkyColours {
        val s = doubleArrayOf(sun.x.toDouble(), sun.y.toDouble(), sun.z.toDouble())
        val zen = atmosphere(doubleArrayOf(0.0, 1.0, 0.0), s, 10, 4)
        val hs = hypot(s[0], s[2]).let { if (it == 0.0) 1.0 else it }
        val toward = atmosphere(doubleArrayOf(s[0] / hs * 0.999, 0.04, s[2] / hs * 0.999), s, 10, 4)
        val away = atmosphere(doubleArrayOf(-s[0] / hs * 0.999, 0.04, -s[2] / hs * 0.999), s, 10, 4)
        val front = atmosphere(doubleArrayOf(0.0, 0.04, 0.999), s, 10, 4)
        val hor = DoubleArray(3) { front[it] * 0.6 + (toward[it] + away[it]) * 0.2 }
        val tr = sunTransmittance(s)
        val vis = smooth(-0.04, 0.03, s[1])
        return SkyColours(V3.of(zen), V3.of(hor), V3.of(tr, vis))
    }
}

/** Which decorations are up, and whether tonight has fireworks (port of holidayFor). */
data class Holiday(val name: String, val fireworks: Boolean)

object Holidays {
    private const val DAY = 86400000L

    private fun date(y: Int, m: Int, d: Int): Calendar = Calendar.getInstance().apply { clear(); set(y, m, d) }

    /** e.g. the 4th Thursday of November. weekday: 0 = Sunday, as in JavaScript. */
    private fun nthWeekday(y: Int, month: Int, weekday: Int, n: Int): Calendar {
        val dow = date(y, month, 1).get(Calendar.DAY_OF_WEEK) - 1
        val first = (weekday - dow + 7) % 7 + 1
        return date(y, month, first + (n - 1) * 7)
    }

    private fun easterSunday(y: Int): Calendar {
        val a = y % 19; val b = y / 100; val c = y % 100; val d = b / 4; val e = b % 4
        val f = (b + 8) / 25; val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30; val i = c / 4; val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7; val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31; val day = ((h + l - 7 * m + 114) % 31) + 1
        return date(y, month - 1, day)
    }

    fun holidayFor(t: Long): Holiday {
        val cal = Calendar.getInstance().apply { timeInMillis = t }
        val y = cal.get(Calendar.YEAR); val mo = cal.get(Calendar.MONTH); val dd = cal.get(Calendar.DAY_OF_MONTH)
        val hh = cal.get(Calendar.HOUR_OF_DAY)
        val day = date(y, mo, dd).timeInMillis
        fun within(from: Long, to: Long) = day in from..to
        val thanksgiving = nthWeekday(y, 10, 4, 4).timeInMillis
        val easter = easterSunday(y).timeInMillis
        val fireworks = (mo == 6 && dd == 4 && hh >= 21) || (mo == 6 && dd == 5 && hh < 1) ||
            (mo == 11 && dd == 31 && hh >= 20) || (mo == 0 && dd == 1 && hh < 2)
        var name = "none"
        if (mo == 11 || (mo == 0 && dd <= 6) || day > thanksgiving) name = "christmas"
        else if (mo == 10) name = "thanksgiving"
        else if (mo == 9) {
            // Leavenworth Oktoberfest: the first three Fri–Sun weekends of October
            val fri = nthWeekday(y, 9, 5, 1).timeInMillis
            var okto = false
            for (w in 0 until 3) {
                val s0 = fri + w * 7 * DAY
                if (within(s0, s0 + 2 * DAY + 3600_000)) okto = true   // +1 h covers a DST change
            }
            name = if (okto) "oktoberfest" else "halloween"
        }
        else if (mo == 6 && dd <= 5) name = "july4"
        else if (mo == 1 && dd in 7..14) name = "valentine"
        else if (mo == 2 && dd in 10..17) name = "stpatrick"
        else if (within(easter - 7 * DAY, easter)) name = "easter"
        return Holiday(name, fireworks)
    }

    val ids = mapOf("none" to 0, "christmas" to 1, "halloween" to 2, "july4" to 3, "newyear" to 1,
        "valentine" to 5, "stpatrick" to 6, "easter" to 7, "oktoberfest" to 8, "thanksgiving" to 9)

    val palettes: Map<String, Array<FloatArray>> = mapOf(
        "none" to arrayOf(floatArrayOf(1.0f, 0.62f, 0.28f), floatArrayOf(1.0f, 0.66f, 0.32f), floatArrayOf(1.0f, 0.58f, 0.25f)),
        "christmas" to arrayOf(floatArrayOf(1.0f, 0.12f, 0.08f), floatArrayOf(1.0f, 0.72f, 0.22f), floatArrayOf(0.12f, 0.85f, 0.25f)),
        "halloween" to arrayOf(floatArrayOf(1.0f, 0.42f, 0.04f), floatArrayOf(0.62f, 0.22f, 1.0f), floatArrayOf(1.0f, 0.60f, 0.10f)),
        "july4" to arrayOf(floatArrayOf(1.0f, 0.10f, 0.10f), floatArrayOf(1.0f, 0.95f, 0.90f), floatArrayOf(0.20f, 0.35f, 1.0f)),
        "valentine" to arrayOf(floatArrayOf(1.0f, 0.10f, 0.22f), floatArrayOf(1.0f, 0.42f, 0.70f), floatArrayOf(1.0f, 0.78f, 0.86f)),
        "stpatrick" to arrayOf(floatArrayOf(0.20f, 1.0f, 0.30f), floatArrayOf(0.75f, 1.0f, 0.70f), floatArrayOf(1.0f, 0.75f, 0.20f)),
        "easter" to arrayOf(floatArrayOf(1.0f, 0.60f, 0.80f), floatArrayOf(0.50f, 0.75f, 1.0f), floatArrayOf(1.0f, 0.95f, 0.50f)),
        "oktoberfest" to arrayOf(floatArrayOf(0.25f, 0.50f, 1.0f), floatArrayOf(1.0f, 1.0f, 1.0f), floatArrayOf(1.0f, 0.70f, 0.35f)),
        "thanksgiving" to arrayOf(floatArrayOf(1.0f, 0.55f, 0.15f), floatArrayOf(1.0f, 0.38f, 0.08f), floatArrayOf(1.0f, 0.72f, 0.38f)),
    )

    val lightColours: Map<String, FloatArray> = mapOf(
        "warm" to floatArrayOf(1.0f, 0.62f, 0.28f), "white" to floatArrayOf(0.85f, 0.92f, 1.0f),
        "red" to floatArrayOf(1.0f, 0.10f, 0.08f), "orange" to floatArrayOf(1.0f, 0.42f, 0.06f),
        "yellow" to floatArrayOf(1.0f, 0.82f, 0.25f), "green" to floatArrayOf(0.15f, 0.95f, 0.30f),
        "blue" to floatArrayOf(0.20f, 0.40f, 1.0f), "purple" to floatArrayOf(0.62f, 0.25f, 1.0f),
        "pink" to floatArrayOf(1.0f, 0.40f, 0.70f),
    )
}
