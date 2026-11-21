package com.matvaughn.weatherwall

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.pow
import kotlin.math.roundToInt

/** Current conditions from Open-Meteo (the same request as the desktop wallpaper). */
data class Weather(
    val code: Int,
    val temp: Double,
    val cloudCover: Double,
    val windMph: Double,
    val windDir: Double,
    val snowDepthM: Double,
    val recentRain: Double,
)

data class Place(val lat: Double, val lon: Double, val name: String, val label: String = name)

object Net {
    private const val TAG = "weatherwall"
    val io = Executors.newCachedThreadPool()

    fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.setRequestProperty("User-Agent", "LiveWeather-Android")
        try {
            if (c.responseCode != 200) throw RuntimeException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    fun weather(lat: Double, lon: Double, fahrenheit: Boolean): Weather {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,weather_code,cloud_cover,wind_speed_10m,wind_direction_10m" +
            "&hourly=snow_depth,precipitation&past_hours=6&forecast_hours=1" +
            "&timezone=auto&wind_speed_unit=mph" + if (fahrenheit) "&temperature_unit=fahrenheit" else ""
        val j = JSONObject(get(url))
        val cur = j.getJSONObject("current")
        val hourly = j.getJSONObject("hourly")
        val sd = hourly.getJSONArray("snow_depth")
        var snow = 0.0
        for (i in 0 until sd.length()) if (!sd.isNull(i)) snow = sd.getDouble(i)
        val pr = hourly.getJSONArray("precipitation")
        var wsum = 0.0
        for (k in 0 until pr.length())
            wsum += (if (pr.isNull(k)) 0.0 else pr.getDouble(k)) * 0.7.pow(pr.length() - 1 - k)
        return Weather(
            code = cur.getInt("weather_code"),
            temp = cur.getDouble("temperature_2m"),
            cloudCover = cur.getDouble("cloud_cover"),
            windMph = cur.getDouble("wind_speed_10m"),
            windDir = cur.getDouble("wind_direction_10m"),
            snowDepthM = snow,
            recentRain = wsum,
        )
    }

    /** Place search (Open-Meteo geocoding), best match first. */
    fun search(name: String): List<Place> {
        val j = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=8&name=" +
            URLEncoder.encode(name.trim(), "UTF-8")))
        val r = j.optJSONArray("results") ?: return emptyList()
        return (0 until r.length()).map { i ->
            val o = r.getJSONObject(i)
            val label = listOf(o.optString("name"), o.optString("admin1"), o.optString("country_code"))
                .filter { it.isNotEmpty() }.joinToString(", ")
            Place(o.getDouble("latitude"), o.getDouble("longitude"), o.getString("name"), label)
        }
    }

    /**
     * Where the phone is. The system's last known (coarse) location if we're
     * allowed to use it, otherwise the city the IP address belongs to. On
     * mobile data the IP can point at the carrier's gateway far away, so the
     * settings screen asks for location permission.
     */
    fun locate(context: Context): Place? {
        deviceLocation(context)?.let { return it }
        for (url in listOf("https://ipapi.co/json/", "https://ipwho.is/")) {
            try {
                val j = JSONObject(get(url))
                if (j.has("success") && !j.optBoolean("success")) continue
                val lat = j.getDouble("latitude"); val lon = j.getDouble("longitude")
                val city = j.optString("city")
                val label = listOf(city, j.optString("region"), j.optString("country_code"))
                    .filter { it.isNotEmpty() }.joinToString(", ")
                return Place(round2(lat), round2(lon), city.ifEmpty { label }, label)
            } catch (e: Exception) {
                Log.w(TAG, "location lookup failed: $url: $e")
            }
        }
        return null
    }

    private fun deviceLocation(context: Context): Place? {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val loc = try {
            listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
                .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
                .maxByOrNull { it.time }
        } catch (e: SecurityException) { null } ?: return null
        // anything older than a day is no better than the IP address
        if (System.currentTimeMillis() - loc.time > 24 * 3600_000L) return null
        val lat = round2(loc.latitude); val lon = round2(loc.longitude)
        return Place(lat, lon, cityName(context, lat, lon) ?: "%.2f, %.2f".format(Locale.ROOT, lat, lon))
    }

    @Suppress("DEPRECATION")
    private fun cityName(context: Context, lat: Double, lon: Double): String? = try {
        if (!Geocoder.isPresent()) null
        else Geocoder(context, Locale.getDefault()).getFromLocation(lat, lon, 1)?.firstOrNull()?.let {
            it.locality ?: it.subAdminArea ?: it.adminArea
        }
    } catch (e: Exception) { null }

    /** ~1 km, so tiny differences between lookups don't refetch the weather. */
    private fun round2(v: Double) = (v * 100).roundToInt() / 100.0
}
