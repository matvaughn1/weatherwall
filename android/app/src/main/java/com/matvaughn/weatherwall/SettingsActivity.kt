package com.matvaughn.weatherwall

import android.Manifest
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.EditTextPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import java.util.Locale

/** The app's only screen: settings, plus a shortcut to set the wallpaper. */
class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null)
            supportFragmentManager.beginTransaction().replace(android.R.id.content, Settings()).commit()
    }

    class Settings : PreferenceFragmentCompat() {
        private lateinit var cfg: Config

        private val askLocation = registerForActivityResult(ActivityResultContracts.RequestPermission()) { locateNow() }

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            setPreferencesFromResource(R.xml.settings, rootKey)
            cfg = Config(requireContext())
            showPlace()

            findPreference<Preference>("SetWallpaper")?.setOnPreferenceClickListener {
                val i = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
                    WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                    ComponentName(requireContext(), WeatherWallpaperService::class.java))
                runCatching { startActivity(i) }.onFailure {
                    startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
                }
                true
            }
            findPreference<SwitchPreferenceCompat>(Config.FOLLOW_LOCATION)?.setOnPreferenceChangeListener { _, v ->
                if (v == true) useHere()
                true
            }
            findPreference<Preference>("UseHere")?.setOnPreferenceClickListener { useHere(); true }
            findPreference<EditTextPreference>("FindPlace")?.setOnPreferenceChangeListener { _, v ->
                search(v.toString()); false
            }
        }

        private fun showPlace(status: String? = null) {
            findPreference<Preference>("PlaceInfo")?.summary = status ?: "%s  (%.3f, %.3f)".format(
                Locale.getDefault(), cfg.placeName, cfg.latitude, cfg.longitude)
        }

        /** Ask for the phone's location once (it's much better than the IP on mobile data). */
        private fun useHere() {
            val ctx = requireContext()
            if (ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED)
                askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            else locateNow()
        }

        private fun locateNow() {
            showPlace("Finding your location…")
            val ctx = requireContext().applicationContext
            Net.io.execute {
                val p = Net.locate(ctx)
                activity?.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    if (p == null) { showPlace("Couldn't find your location. Search for a place instead."); return@runOnUiThread }
                    cfg.setPlace(p.lat, p.lon, p.name.ifEmpty { p.label })
                    showPlace()
                }
            }
        }

        private fun search(name: String) {
            if (name.isBlank()) return
            showPlace("Searching…")
            Net.io.execute {
                val r = runCatching { Net.search(name) }.getOrDefault(emptyList())
                activity?.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    if (r.isEmpty()) { showPlace(); Toast.makeText(requireContext(), "No places found", Toast.LENGTH_SHORT).show(); return@runOnUiThread }
                    AlertDialog.Builder(requireContext())
                        .setTitle("Choose a place")
                        .setItems(r.map { it.label }.toTypedArray()) { _, i ->
                            val p = r[i]
                            // picking a place by hand stops following the phone around
                            findPreference<SwitchPreferenceCompat>(Config.FOLLOW_LOCATION)?.isChecked = false
                            cfg.setPlace(p.lat, p.lon, p.name)
                            showPlace()
                        }
                        .setOnCancelListener { showPlace() }
                        .show()
                }
            }
        }
    }
}
