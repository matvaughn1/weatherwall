package com.matvaughn.weatherwall

import android.content.Context
import android.util.Log
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** A value that eases toward its target, like a QML Behavior + NumberAnimation. */
class Anim(var value: Double, private val easing: (Double) -> Double = Ease.linear) {
    private var from = value; private var to = value; private var start = 0L; private var dur = 0L
    var active = false; private set
    val target get() = to

    fun set(target: Double, durationMs: Long, animate: Boolean, now: Long) {
        if (!animate || durationMs <= 0) { value = target; to = target; active = false; return }
        if (target == to) return
        from = value; to = target; start = now; dur = durationMs; active = true
    }

    fun update(now: Long): Double {
        if (active) {
            val t = ((now - start).toDouble() / dur).coerceIn(0.0, 1.0)
            value = from + (to - from) * easing(t)
            if (t >= 1.0) active = false
        }
        return value
    }
}

object Ease {
    val linear: (Double) -> Double = { it }
    val inOutSine: (Double) -> Double = { -(cos(PI * it) - 1) / 2 }
    val inOutQuad: (Double) -> Double = { if (it < 0.5) 2 * it * it else 1 - (-2 * it + 2).let { v -> v * v } / 2 }
    val outQuad: (Double) -> Double = { 1 - (1 - it) * (1 - it) }
    val outCubic: (Double) -> Double = { 1 - (1 - it).let { v -> v * v * v } }
}

/** One of the two photo layers that cross-fade into each other. */
class PhotoSlot {
    @Volatile var photo: PhotoInfo? = null
    @Volatile var ready = false
    @Volatile var aspect = 1.5f
    var skyline: FloatArray? = null
    val opacity = Anim(0.0, Ease.inOutQuad)
}

/**
 * Everything main.qml works out from the weather, the time and the settings,
 * updated once per frame on the render thread. Network work happens on
 * Net.io; results are handed back through @Volatile fields.
 */
class Scene(val context: Context, val photos: PhotoLibrary) {
    private val TAG = "weatherwall"
    var cfg = Config(context)

    // ── size ──
    var width = 1; var height = 1            // surface pixels
    var dp = 1f                              // pixels per QML/dp unit
    val logicalW get() = width / dp
    val logicalH get() = height / dp
    /** Home-screen page offset from the launcher, 0 … 1 (0.5 when it doesn't send one). */
    @Volatile var xOffset = 0.5f

    // ── live weather ──
    @Volatile var weather: Weather? = null
    @Volatile var here: Place? = null
    var loaded = false
    private var lastWeatherFetch = 0L
    private var nextWeatherFetch = 0L
    private var nextLocate = 0L
    private var fetchedFor = ""

    // ── derived, refreshed every frame ──
    var now = System.currentTimeMillis()
    var simTime = now
    var kind = "partly"; var intensity = 0.0; var effCode = 2
    var effCloud = 50.0; var effWind = 3.0
    var sunDir = V3(0f, 0.5f, 0.8f); var moonDir = V3(0f, -1f, 0f); var moonPhase = 0.0
    var nightness = 0.0
    var sky = Astro.SkyColours(V3.ZERO, V3.ZERO, V3.ZERO)
    private var skyFor = Long.MIN_VALUE
    var holiday = Holiday("none", false)
    private var holidayFor = Long.MIN_VALUE
    var mountainSnow = 1.0
    var windX = 0.0; var windZ = 1.0
    var windOffX = 0.0; var windOffY = 0.0
    var clock = 0.0
    var placeName = ""

    val coverage = Anim(0.5, Ease.inOutSine)
    val darkness = Anim(0.0)
    val fog = Anim(0.0, Ease.inOutSine)
    val snowGround = Anim(0.0)
    val wetness = Anim(0.0)
    val glassWet = Anim(0.0)
    val patioLights = Anim(0.0, Ease.inOutQuad)
    val fwLevel = Anim(0.0, Ease.outCubic)
    var fwColour = floatArrayOf(1f, 1f, 1f)
    var flash = 0.0
    private var strikeAt = -1L
    private var nextStrike = 0L
    private var settledAt = 0L
    val settled get() = now >= settledAt

    // ── photos ──
    val slotA = PhotoSlot(); val slotB = PhotoSlot()
    var aFront = true
    val front get() = if (aFront) slotA else slotB
    val back get() = if (aFront) slotB else slotA
    var chosen: PhotoInfo? = null
    private var chosenKey = ""
    private var choiceDirty = true

    // ── particles ──
    val particles = Particles()
    private val gRainFar: Int; private val gRainNear: Int; private val gSnow: Int
    private val gShell: Int; private val gTail: Int
    private val gStars = IntArray(6); private val gSparks = IntArray(6)
    private val gWillow: Int; private val gWillowSpark: Int; private val gSmoke: Int; private val gFlash: Int
    val weatherGroups: Set<Int>
    private val kitColours = listOf("#ff2a1c", "#fff2e2", "#3c6cff", "#ffbf4a", "#36ff6a", "#c45cff").map { hex(it) }
    private var rainAccFar = 0.0; private var rainAccNear = 0.0; private var snowAcc = 0.0
    private class Shell(val at: Long, val x: Float, val y: Float)
    private val pending = ArrayList<Shell>()
    private var nextLaunch = 0L

    init {
        val P = Particles.Shape
        gRainFar = particles.add(Particles.Group(1f, 1f, 1f, alpha = 0.18f, shape = P.RAIN, autoRotate = true))
        gRainNear = particles.add(Particles.Group(1f, 1f, 1f, alpha = 0.32f, shape = P.RAIN, autoRotate = true))
        gSnow = particles.add(Particles.Group(1f, 1f, 1f, alpha = 0.85f, alphaVar = 0.3f, shape = P.SNOW, wander = 28f))
        weatherGroups = setOf(gRainFar, gRainNear, gSnow)

        gShell = particles.add(Particles.Group(1f, 0.886f, 0.69f))
        gTail = particles.add(Particles.Group(1f, 0.604f, 0.235f, colorVar = 0.1f, alpha = 0.7f))
        for (k in 0 until 6) {
            val c = kitColours[k]
            gStars[k] = particles.add(Particles.Group(c[0], c[1], c[2], colorVar = 0.04f, friction = 1.9f))
            val l = lighter(c, 1.25f)
            gSparks[k] = particles.add(Particles.Group(l[0], l[1], l[2], colorVar = 0.1f, alpha = 0.55f))
        }
        gWillow = particles.add(Particles.Group(1f, 0.702f, 0.278f, friction = 1.4f))
        gWillowSpark = particles.add(Particles.Group(1f, 0.812f, 0.502f, alpha = 0.45f))
        gSmoke = particles.add(Particles.Group(0.2f, 0.192f, 0.176f, alpha = 0.035f, alphaVar = 0.015f,
            shape = P.SMOKE, rotationVar = 180f))
        gFlash = particles.add(Particles.Group(1f, 0.945f, 0.839f))
        settledAt = System.currentTimeMillis() + 4000
    }

    /** Trails and gravity depend on the surface size, so set them up once it's known. */
    private fun setupFireworks() {
        val d = dp
        val gp = particles.groups
        gp[gShell].gravity = height * 0.5f
        gp[gShell].trail = Particles.Trail(gTail, 90f, 0.65f, 0.25f, 3.5f * d, 1f * d, 0.5f * d, 90f, 25f, 30f * d, 20f * d, 1500)
        for (k in 0 until 6) {
            gp[gStars[k]].gravity = height * 0.07f
            gp[gStars[k]].trail = Particles.Trail(gSparks[k], 26f, 0.7f, 0.4f, 2.6f * d, 1.2f * d, 0.3f * d, 90f, 30f, 14f * d, 10f * d, 6000)
        }
        gp[gWillow].gravity = height * 0.07f
        gp[gWillow].trail = Particles.Trail(gWillowSpark, 40f, 1.6f, 0.6f, 2.4f * d, 1f * d, 0.4f * d, 90f, 15f, 10f * d, 8f * d, 9000)
    }

    fun resize(w: Int, h: Int, density: Float) {
        width = max(1, w); height = max(1, h); dp = max(1f, density)
        particles.clear(); pending.clear()
        setupFireworks()
    }

    fun reloadConfig() {
        cfg = Config(context)
        choiceDirty = true; chosenKey = ""
        nextWeatherFetch = 0L
        if (cfg.followLocation) nextLocate = 0L
        settledAt = System.currentTimeMillis() + 4000
    }

    // ── network ──
    private fun lat() = here?.takeIf { cfg.followLocation }?.lat ?: cfg.latitude
    private fun lon() = here?.takeIf { cfg.followLocation }?.lon ?: cfg.longitude

    private fun network(t: Long) {
        if (cfg.followLocation && t >= nextLocate) {
            nextLocate = t + 2 * 3600_000L
            Net.io.execute {
                val p = Net.locate(context)
                if (p == null) { nextLocate = System.currentTimeMillis() + 300_000L; return@execute }
                if (here == null || here!!.lat != p.lat || here!!.lon != p.lon || here!!.name != p.name) {
                    here = p
                    // remember it, so a restart (or a failed lookup) starts here
                    cfg.setPlace(p.lat, p.lon, p.name)
                }
            }
        }
        val key = "${lat()},${lon()},${cfg.fahrenheit}"
        if (key != fetchedFor) { fetchedFor = key; nextWeatherFetch = 0L }
        if (t >= nextWeatherFetch) {
            nextWeatherFetch = t + max(5, cfg.refreshMinutes) * 60_000L
            val la = lat(); val lo = lon(); val f = cfg.fahrenheit
            Net.io.execute {
                try {
                    weather = Net.weather(la, lo, f)
                    lastWeatherFetch = System.currentTimeMillis()
                } catch (e: Exception) {
                    Log.w(TAG, "weather fetch failed: $e")
                    nextWeatherFetch = System.currentTimeMillis() + 120_000L
                }
            }
        }
    }

    // ── weather codes ──
    private val previewCodes = mapOf("clear" to 0, "partly" to 2, "cloudy" to 3, "fog" to 45, "rain" to 63, "snow" to 73, "storm" to 95)
    private val previewCloud = mapOf("clear" to 0.0, "partly" to 40.0, "cloudy" to 100.0, "fog" to 100.0, "rain" to 100.0, "snow" to 100.0, "storm" to 100.0)

    fun classify(c: Int) = when {
        c <= 1 -> "clear"; c == 2 -> "partly"; c == 3 -> "cloudy"; c == 45 || c == 48 -> "fog"
        c in 51..67 -> "rain"; c in 71..77 -> "snow"; c in 80..82 -> "rain"; c == 85 || c == 86 -> "snow"
        c >= 95 -> "storm"; else -> "cloudy"
    }

    private val intensities = mapOf(51 to .25, 53 to .4, 55 to .55, 56 to .3, 57 to .5, 61 to .4, 63 to .7, 65 to 1.0,
        66 to .45, 67 to .8, 71 to .35, 73 to .65, 75 to 1.0, 77 to .3, 80 to .5, 81 to .8, 82 to 1.0, 85 to .55, 86 to 1.0,
        95 to .9, 96 to 1.0, 99 to 1.0)

    fun describe(c: Int) = mapOf(0 to "Clear", 1 to "Mostly clear", 2 to "Partly cloudy", 3 to "Overcast", 45 to "Fog",
        48 to "Freezing fog", 51 to "Light drizzle", 53 to "Drizzle", 55 to "Heavy drizzle", 56 to "Freezing drizzle",
        57 to "Freezing drizzle", 61 to "Light rain", 63 to "Rain", 65 to "Heavy rain", 66 to "Freezing rain",
        67 to "Freezing rain", 71 to "Light snow", 73 to "Snow", 75 to "Heavy snow", 77 to "Snow grains",
        80 to "Rain showers", 81 to "Rain showers", 82 to "Violent showers", 85 to "Snow showers",
        86 to "Heavy snow showers", 95 to "Thunderstorm", 96 to "Thunderstorm, hail", 99 to "Thunderstorm, hail")[c] ?: ""

    val photoMode get() = cfg.sceneMode == "photos"
    val busy get() = kind == "rain" || kind == "storm" || kind == "snow" || fireworksOn
    val fireworksOn get() = holiday.fireworks && nightness > 0.5
    val fps get() = if (busy) 30 else 15

    // ── per frame ──
    fun update(t: Long, dtIn: Double) {
        val dt = min(0.25, max(0.0, dtIn))
        now = t
        network(t)
        val w = weather
        if (w != null) loaded = true
        val code = w?.code ?: 2
        val pc = cfg.previewCondition
        effCode = previewCodes[pc] ?: code
        kind = classify(effCode)
        intensity = intensities[effCode] ?: 0.0
        effCloud = if (pc == "auto") w?.cloudCover ?: 50.0 else previewCloud[pc] ?: 50.0
        effWind = if (pc == "auto") w?.windMph ?: 3.0 else if (kind == "storm") 22.0 else 6.0
        placeName = here?.takeIf { cfg.followLocation }?.name ?: cfg.placeName

        // the scene's time: now, or a fixed time of day for the preview
        val cal = Calendar.getInstance().apply { timeInMillis = t }
        when (cfg.previewTime) {
            "day" -> cal.apply { set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 30); set(Calendar.SECOND, 0) }
            "dusk" -> cal.apply { set(Calendar.HOUR_OF_DAY, 16); set(Calendar.MINUTE, 22); set(Calendar.SECOND, 0) }
            "night" -> cal.apply { set(Calendar.HOUR_OF_DAY, 22); set(Calendar.MINUTE, 30); set(Calendar.SECOND, 0) }
        }
        simTime = cal.timeInMillis
        // sun, sky colours and holidays only change by the minute
        val minute = simTime / 60_000L
        if (minute != skyFor) {
            skyFor = minute
            val s = Astro.solar(simTime, lat(), lon())
            sunDir = Astro.skyDir(s.elev, s.az)
            nightness = smooth(0.02, -0.15, sunDir.y.toDouble())
            moonPhase = Astro.moonPhase(simTime)
            moonDir = Astro.moonDir(cal, nightness)
            sky = Astro.skyColours(sunDir)
        }
        if (minute != holidayFor) { holidayFor = minute; holiday = computeHoliday() }

        // weather → scene parameters, easing in like the QML Behaviors
        val anim = settled
        val cov = clamp01(when (kind) {
            "clear" -> effCloud / 100 * 0.35; "partly" -> 0.25 + effCloud / 100 * 0.3
            "cloudy" -> 0.55 + effCloud / 100 * 0.45; else -> 1.0 })
        coverage.set(cov, 15000, anim, t)
        darkness.set(when (kind) { "storm" -> 0.9; "rain" -> 0.25 + intensity * 0.45; "snow" -> 0.25; "cloudy" -> 0.15; else -> 0.0 }, 15000, anim, t)
        fog.set(when (kind) { "fog" -> 0.85; "rain" -> 0.12 + intensity * 0.2; "snow" -> 0.15 + intensity * 0.25; "storm" -> 0.3; else -> 0.0 },
            20000, anim || pc == "fog", t)
        val sg = if (pc == "snow") 0.8 else if (pc != "auto") 0.0 else clamp01((w?.snowDepthM ?: 0.0) / 0.4)
        snowGround.set(sg, 60000, anim, t)
        val rr = w?.recentRain ?: 0.0
        wetness.set(if (snowGround.value > 0.3) 0.0
            else if (kind == "rain" || kind == "storm") max(0.65 + intensity * 0.35, clamp01(rr / 2))
            else if (pc != "auto") 0.0 else clamp01(rr / 2), 30000, anim, t)
        val gw = if (kind == "rain" || kind == "storm") 0.35 + 0.65 * max(intensity, if (kind == "storm") 1.0 else 0.0) else 0.0
        glassWet.set(gw, if (gw > 0) 8000 else 60000, true, t)
        val power = cfg.lightsPower
        patioLights.set(if (power == "on") 1.0 else if (power == "off") 0.0 else smooth(0.06, -0.04, sunDir.y.toDouble()), 1200, true, t)
        for (a in listOf(coverage, darkness, fog, snowGround, wetness, glassWet, patioLights, fwLevel)) a.update(t)

        val m = Calendar.getInstance().apply { timeInMillis = simTime }.get(Calendar.MONTH)
        val seasonal = doubleArrayOf(1.0, 1.0, 0.9, 0.75, 0.55, 0.35, 0.15, 0.1, 0.25, 0.5, 0.8, 1.0)[m]
        mountainSnow = max(seasonal, if (snowGround.value > 0.05) 1.0 else 0.0)

        // wind and the animation clock
        val wr = (w?.windDir ?: 270.0) * PI / 180
        windX = sin(wr); windZ = cos(wr)
        val speed = (0.006 + min(effWind, 40.0) * 0.0016) * (1 - nightness * 0.45)
        windOffX -= windX * speed * dt; windOffY -= windZ * speed * dt
        clock += dt

        lightning(t)
        choosePhoto()
        updateSlots(t)
        weatherParticles(dt)
        fireworks(t)
        particles.update(dt.toFloat())
    }

    private fun computeHoliday(): Holiday {
        val ph = cfg.previewHoliday
        if (ph != "auto") return Holiday(if (ph == "newyear") "christmas" else ph, ph == "july4" || ph == "newyear")
        val h = Holidays.holidayFor(simTime)
        when (cfg.decorations) {
            "off" -> return Holiday("none", h.fireworks)
            "always" -> if (h.name == "none") {
                // between holidays: the next one's decorations are already up
                for (d in 1..120) {
                    val n = Holidays.holidayFor(simTime + d * 86400000L).name
                    if (n != "none") return Holiday(n, false)
                }
            }
        }
        return h
    }

    // ── colours ──
    val pal get() = Holidays.palettes[holiday.name] ?: Holidays.palettes.getValue("none")
    val lightsColour: String get() {
        val c = cfg.lightsColour
        if (c != "random") return c
        val opts = listOf("multi", "multi", "christmas", "july4", "halloween", "valentine", "easter",
            "warm", "white", "red", "orange", "yellow", "green", "blue", "purple", "pink")
        val key = chosenKey + (chosen?.name ?: "")
        var h = 7L
        for (ch in key) h = (h * 31 + ch.code) and 0xffffffffL
        return opts[(h % opts.size).toInt()]
    }
    fun stringColour(k: Int): FloatArray {
        val c = lightsColour
        Holidays.lightColours[c]?.let { return it }
        return (Holidays.palettes[c] ?: pal)[k]
    }

    // ── photo choice (port of wantedBuckets / periodKey / pickPhoto / choose) ──
    val timeBand get() = if (nightness > 0.6) "night" else if (sunDir.y < 0.14 && sunDir.y > -0.09) "dusk" else "day"
    private val season: String get() {
        val c = Calendar.getInstance().apply { timeInMillis = simTime }
        val m = c.get(Calendar.MONTH); val d = c.get(Calendar.DAY_OF_MONTH)
        if (m == 11 || m <= 1 || snowGround.value > 0.1) return "winter"
        if ((m == 8 && d >= 20) || m == 9 || (m == 10 && d < 25)) return "autumn"
        return "summer"
    }
    private fun wantedBuckets(): List<String> {
        val n = timeBand == "night"; val dk = timeBand == "dusk"
        val snowy = kind == "snow" || snowGround.value > 0.2
        val w = ArrayList<String>()
        if (holiday.name == "christmas" && (n || dk)) w += listOf("christmas", "snow_night")
        if (holiday.name == "halloween" && (n || dk)) w += "halloween"
        if (kind == "fog") w += "fog"
        if (kind == "storm") w += if (n) "rain_night" else "storm"
        if (snowy) w += if (n) listOf("snow_night") else if (dk) listOf("dusk_winter", "snow_day") else listOf("snow_day")
        if (kind == "rain" || kind == "storm") w += if (n) listOf("rain_night") else listOf("rain_day", "cloudy_day")
        if (kind == "cloudy" && !n) w += "cloudy_day"
        if (n) w += if (snowy) listOf("snow_night", "clear_night") else listOf("clear_night")
        else if (dk) w += if (season == "winter") listOf("dusk_winter", "dusk") else listOf("dusk")
        else w += when (season) { "autumn" -> listOf("autumn", "clear_day"); "winter" -> listOf("snow_day", "clear_day"); else -> listOf("clear_day") }
        return w + listOf("clear_day", "cloudy_day", "snow_day")
    }
    private val isNightPeriod get() = sunDir.y < -0.02
    private fun periodKey(wanted: List<String>): String {
        val c = Calendar.getInstance().apply { timeInMillis = simTime }
        if (isNightPeriod && c.get(Calendar.HOUR_OF_DAY) < 12) c.timeInMillis = simTime - 86400000L
        // JavaScript months count from 0, like Calendar's
        val day = "${c.get(Calendar.YEAR)}-${c.get(Calendar.MONTH)}-${c.get(Calendar.DAY_OF_MONTH)}"
        return when (cfg.photoChange) {
            "daily" -> day
            "weather" -> day + (if (isNightPeriod) "n" else "d") + wanted.joinToString(",")
            else -> day + if (isNightPeriod) "n" else "d"
        }
    }
    private fun placeOk(p: PhotoInfo) = when (cfg.places) { "towns" -> p.scene != "wild"; "nature" -> p.scene == "wild"; else -> true }
    private fun pickPhoto(buckets: List<String>, key: String): PhotoInfo? {
        val lib = photos.photos
        val mix = cfg.places == "mix"
        for (b in buckets) {
            var list = lib.filter { it.bucket == b && placeOk(it) }
            if (holiday.fireworks && timeBand == "night") list.filter { it.scene != "wild" }.let { if (it.isNotEmpty()) list = it }
            if (list.isEmpty() && !mix) continue
            if (list.isNotEmpty()) return list[(fnv(key) % list.size).toInt()]
        }
        if (!mix) for (b in buckets) {
            val list = lib.filter { it.bucket == b }
            if (list.isNotEmpty()) return list[key.length % list.size]
        }
        return null
    }
    private var lastPeriodKey = ""
    private fun choosePhoto() {
        if (photos.photos.isEmpty()) return
        val wanted = wantedBuckets()
        val pk = periodKey(wanted)
        if (pk != lastPeriodKey) { lastPeriodKey = pk; choiceDirty = true }
        if (!choiceDirty) return
        choiceDirty = false
        if (chosenKey == pk && chosen != null) return
        val key = pk
        if (holiday.fireworks && isNightPeriod) {
            val list = photos.photos.filter { it.name in photos.fireworksViews }
            if (list.isNotEmpty()) { chosen = list[(fnv(key) % list.size).toInt()]; chosenKey = pk; return }
        }
        val period = if (cfg.photoChange == "daily")
            wanted.filter { it !in PhotoLibrary.nightBuckets } + "clear_day" else wanted
        chosen = pickPhoto(period, key)
        chosenKey = pk
    }

    /** Port of photoView: load the wanted photo into the back layer, swap when it's ready. */
    private fun updateSlots(t: Long) {
        val want = chosen
        if (slotA.photo == null && slotB.photo == null && want != null) {
            slotA.photo = want; aFront = true
            slotA.opacity.set(1.0, 0, false, t); slotB.opacity.set(0.0, 0, false, t)
        } else if (want != null && front.photo != want) {
            if (back.photo == want) {
                if (back.ready) swap(t)
            } else {
                back.ready = false; back.photo = want
            }
        }
        slotA.opacity.update(t); slotB.opacity.update(t)
        // faded out and not the next photo: let its textures go
        for (s in listOf(slotA, slotB))
            if (s !== front && !s.opacity.active && s.opacity.value == 0.0 && s.photo != null && s.photo != want) {
                s.photo = null; s.ready = false
            }
    }
    private fun swap(t: Long) {
        aFront = !aFront
        front.opacity.set(1.0, 3000, true, t)
        back.opacity.set(0.0, 3000, true, t)
    }

    // ── per-layer photo parameters (PhotoLayer in main.qml) ──
    val zoom get() = 1.05 + 0.035 * sin(clock / 700)
    fun panX(s: PhotoSlot): Double {
        val drift = 0.012 * sin(clock / 830)
        if (!cfg.scrollPhoto) return drift
        // phones are tall: let the home-screen pages pan across the photo's width
        val visible = (logicalW / logicalH) / s.aspect / zoom
        val room = max(0.0, (1 - visible) / 2 - 0.015)
        return drift + (xOffset - 0.5) * 2 * room
    }
    val panY get() = 0.006 * cos(clock / 1100)

    /** Photo coordinates (0..1) to screen fractions, matching the shader's fit + drift. */
    fun toScreen(s: PhotoSlot, px: Float, py: Float): Pair<Float, Float> {
        val sa = logicalW / logicalH; val pa = s.aspect
        var fx = 0.5 + (px - panX(s) - 0.5) * zoom; var fy = 0.5 + (py - panY - 0.5) * zoom
        if (pa > sa) fx = 0.5 + (fx - 0.5) * pa / sa else fy = 0.5 + (fy - 0.5) * sa / pa
        return fx.toFloat() to fy.toFloat()
    }

    // ── lightning ──
    private fun lightning(t: Long) {
        if (kind == "storm") {
            if (nextStrike == 0L) nextStrike = t + 6000
            if (t >= nextStrike) { strikeAt = t; nextStrike = t + 5000 + (Random.nextDouble() * 15000).toLong() }
        } else nextStrike = 0L
        flash = if (strikeAt < 0) 0.0 else {
            val e = (t - strikeAt).toDouble()
            when {
                e < 60 -> e / 60
                e < 170 -> 1 - 0.85 * (e - 60) / 110
                e < 220 -> 0.15 + 0.65 * (e - 170) / 50
                e < 1120 -> 0.8 * (1 - Ease.outQuad((e - 220) / 900))
                else -> { strikeAt = -1; 0.0 }
            }
        }
    }

    // ── rain and snow (drawn scene only; the photo shader draws its own) ──
    private fun weatherParticles(dt: Double) {
        if (photoMode || dt <= 0) { rainAccFar = 0.0; rainAccNear = 0.0; snowAcc = 0.0; return }
        val d = dp; val H = height.toFloat(); val W = width.toFloat()
        val raining = kind == "rain" || kind == "storm"
        val night = nightness.toFloat()
        val tint = floatArrayOf(0.55f + 0.35f * (1 - night), 0.6f + 0.3f * (1 - night), 0.68f + 0.27f * (1 - night))
        if (raining) {
            val vy = H * 1.2f
            val vx = (windX * min(effWind, 40.0) * 14).toFloat() * d
            val slant = abs(vx) * H / vy
            val rate = (if (kind == "storm") 1.0 else intensity) * logicalW
            val x0 = if (vx > 0) -slant else 0f
            rainAccFar += rate * 0.6 * dt
            while (rainAccFar >= 1) {
                rainAccFar -= 1
                emitTinted(gRainFar, tint, x0 + Random.nextFloat() * (W + slant), -40f * d,
                    vx * 0.75f + vary(15f * d), vy * 0.75f + vary(vy * 0.08f), (H + 80 * d) / (vy * 0.75f), 20f * d + vary(6f * d))
            }
            rainAccNear += rate * 0.22 * dt
            while (rainAccNear >= 1) {
                rainAccNear -= 1
                emitTinted(gRainNear, tint, x0 + Random.nextFloat() * (W + slant), -60f * d,
                    vx + vary(25f * d), vy + vary(vy * 0.1f), (H + 120 * d) / vy, 44f * d + vary(10f * d))
            }
        }
        if (kind == "snow") {
            snowAcc += intensity * logicalW * 0.09 * dt
            val a = (0.85 - nightness * 0.3).toFloat()
            while (snowAcc >= 1) {
                snowAcc -= 1
                val s = 8f * d + vary(5f * d)
                particles.emit(gSnow, -W * 0.2f + Random.nextFloat() * W * 1.4f, -30f * d,
                    (windX * min(effWind, 30.0) * 4).toFloat() * d + vary(15f * d), (75f + vary(30f)) * d,
                    logicalH / 60f, s, s)
                particles.setLastAlpha((a + vary(0.3f)).coerceIn(0f, 1f))
            }
        }
    }
    private fun emitTinted(g: Int, tint: FloatArray, x: Float, y: Float, vx: Float, vy: Float, life: Float, size: Float) {
        particles.emit(g, x, y, vx, vy, life, size, size)
        particles.tintLast(tint)
    }
    private fun vary(v: Float) = (Random.nextFloat() * 2 - 1) * v

    // ── fireworks ──
    private fun spot(): Triple<Float, Float, Float>? {
        val W = width.toFloat(); val H = height.toFloat()
        val sky = ArrayList<Pair<Float, Float>>()
        val s = front
        val line = s.skyline
        if (photoMode && line != null) {
            val n = line.size
            for (i in 0 until n) {
                val p = toScreen(s, (i + 0.5f) / n, line[i])
                if (p.first > 0.06f && p.first < 0.94f && p.second > 0.22f) sky += p
            }
        }
        if (!photoMode) for (i in 1 until 16) sky += (i / 16f) to 0.62f
        if (sky.isEmpty()) return null
        val p = sky[Random.nextInt(sky.size)]
        val top = 0.06f; val bottom = max(top + 0.04f, min(p.second - 0.1f, 0.55f))
        return Triple(p.first * W, (top + Random.nextFloat() * (bottom - top)) * H, min(1.02f, p.second + 0.06f) * H)
    }

    private fun launch(t: Long) {
        val s = spot() ?: return
        val g = height * 0.5f
        val rise = s.third - s.second
        val v = sqrt(2 * g * rise); val tt = v / g
        val drift = ((Random.nextFloat() - 0.5f) * 30 + (windX * min(effWind, 20.0) * 1.5).toFloat()) * dp
        particles.emit(gShell, s.first - drift * tt, s.third, drift, -v, tt, 5f * dp, 4f * dp)
        pending += Shell(t + (tt * 1000).toLong(), s.first, s.second)
    }

    private fun bang(b: Shell) {
        val scale = 0.75f + Random.nextFloat() * 0.6f
        val R = height * 0.16f * scale
        val d = dp
        if (Random.nextFloat() < 0.2f) {
            particles.burst(gWillow, (110 * scale).roundToInt(), b.x, b.y, 3.6f, 0.8f, 5f * d, 1f * d, 2f * d,
                0f, 180f, R * 1.4f, R * 0.45f)
            fwColour = floatArrayOf(1.0f, 0.72f, 0.35f)
        } else {
            val kits = if (holiday.name == "july4" || cfg.previewHoliday == "july4") 4 else 6
            val k = Random.nextInt(kits)
            particles.burst(gStars[k], (150 * scale).roundToInt(), b.x, b.y, 1.9f, 0.7f, 8.5f * d, 2f * d, 2f * d,
                0f, 180f, R * 1.9f, R * 0.7f)
            if (Random.nextFloat() < 0.3f) {
                val k2 = Random.nextInt(kits)
                particles.burst(gStars[k2], (60 * scale).roundToInt(), b.x, b.y, 1.9f, 0.7f, 8.5f * d, 2f * d, 2f * d,
                    0f, 180f, R * 1.1f, R * 0.3f)
            }
            fwColour = kitColours[k].copyOf()
        }
        val H = height.toFloat()
        val ax = (windX * min(effWind, 20.0) * 0.4).toFloat() * d
        particles.burst(gSmoke, 4, b.x, b.y, 11f, 3f, H * 0.07f, H * 0.03f, H * 0.22f, 0f, 180f, 14f * d, 8f * d,
            accX = ax, accY = -1.5f * d)
        particles.emit(gFlash, b.x, b.y, 0f, 0f, 0.26f, H * 0.09f, H * 0.03f)
        fwLevel.set(0.45 * scale * (0.6 + 0.4 * (b.y / H)), 0, false, now)
        fwLevel.set(0.0, 2400, true, now)
    }

    private fun fireworks(t: Long) {
        if (!fireworksOn) { pending.clear(); nextLaunch = 0L; return }
        if (nextLaunch == 0L) nextLaunch = t + 1200
        if (t >= nextLaunch) {
            val volley = if (Random.nextFloat() < 0.18f) 2 + Random.nextInt(3) else 1
            repeat(volley) { launch(t) }
            nextLaunch = t + if (volley > 1) (2500 + Random.nextFloat() * 2000).toLong() else (700 + Random.nextFloat() * 2600).toLong()
        }
        val it = pending.iterator()
        while (it.hasNext()) { val b = it.next(); if (b.at <= t) { it.remove(); bang(b) } }
    }

    /** Fireworks (or their smoke) still on screen: keep drawing the fireworks layer. */
    val fireworksLive get() = fireworksOn || fwLevel.value > 0 ||
        particles.count > weatherGroups.sumOf { particles.groups[it].alive }

    // ── readout ──
    fun readout(): Triple<String, String, String>? {
        if (!cfg.showInfo || !loaded) return null
        val w = weather ?: return null
        val t = w.temp.roundToInt().toString() + if (cfg.fahrenheit) "°F" else "°C"
        val d = describe(effCode) + if (cfg.previewCondition != "auto") "  (preview)" else ""
        val time = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(now))
        return Triple(t, d, "$placeName · $time")
    }

    companion object {
        fun hex(s: String): FloatArray {
            val v = s.removePrefix("#").toLong(16)
            return floatArrayOf(((v shr 16) and 255) / 255f, ((v shr 8) and 255) / 255f, (v and 255) / 255f)
        }
        /** Qt.lighter: scale the HSV value (and ease saturation) like QColor::lighter. */
        fun lighter(c: FloatArray, f: Float): FloatArray {
            val hsv = FloatArray(3)
            android.graphics.Color.RGBToHSV((c[0] * 255).toInt(), (c[1] * 255).toInt(), (c[2] * 255).toInt(), hsv)
            var v = hsv[2] * f
            if (v > 1f) { hsv[1] = max(0f, hsv[1] - (v - 1f)); v = 1f }
            hsv[2] = v
            val o = android.graphics.Color.HSVToColor(hsv)
            return floatArrayOf(((o shr 16) and 255) / 255f, ((o shr 8) and 255) / 255f, (o and 255) / 255f)
        }
    }
}
