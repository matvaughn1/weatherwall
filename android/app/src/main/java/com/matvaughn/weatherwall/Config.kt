package com.matvaughn.weatherwall

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager

/**
 * The same settings as the desktop wallpaper (package/contents/config/main.xml),
 * stored in the app's default SharedPreferences. Phones move about, so
 * "follow my current location" is on by default here.
 */
class Config(context: Context) {
    val prefs: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)

    private fun str(k: String, d: String) = prefs.getString(k, d) ?: d
    private fun bool(k: String, d: Boolean) = prefs.getBoolean(k, d)
    private fun dbl(k: String, d: Double) = prefs.getString(k, null)?.toDoubleOrNull() ?: d

    val latitude get() = dbl(LATITUDE, 40.7128)
    val longitude get() = dbl(LONGITUDE, -74.0060)
    val placeName get() = str(PLACE_NAME, "New York")
    val followLocation get() = bool(FOLLOW_LOCATION, true)
    val fahrenheit get() = bool("Fahrenheit", true)
    val showInfo get() = bool("ShowInfo", true)
    val refreshMinutes get() = str("RefreshMinutes", "10").toIntOrNull() ?: 10
    val previewCondition get() = str("PreviewCondition", "auto")
    val previewTime get() = str("PreviewTime", "auto")
    val previewHoliday get() = str("PreviewHoliday", "auto")
    val showPatio get() = bool("ShowPatio", true)
    val sceneMode get() = str("SceneMode", "photos")
    val liveSky get() = bool("LiveSky", true)
    val lightsPower get() = str("LightsPower", "auto")
    val lightsColour get() = str("LightsColour", "auto")
    val decorations get() = str("Decorations", "always")
    val patioStyle get() = str("PatioStyle", "auto")
    val photoChange get() = str("PhotoChange", "twice")
    val places get() = str("Places", "mix")
    /** Let the home-screen pages pan across the photo (when the launcher sends offsets). */
    val scrollPhoto get() = bool("ScrollPhoto", true)

    fun setPlace(lat: Double, lon: Double, name: String) {
        prefs.edit()
            .putString(LATITUDE, "%.4f".format(java.util.Locale.ROOT, lat))
            .putString(LONGITUDE, "%.4f".format(java.util.Locale.ROOT, lon))
            .putString(PLACE_NAME, name)
            .apply()
    }

    companion object {
        const val LATITUDE = "Latitude"
        const val LONGITUDE = "Longitude"
        const val PLACE_NAME = "PlaceName"
        const val FOLLOW_LOCATION = "FollowLocation"
    }
}
