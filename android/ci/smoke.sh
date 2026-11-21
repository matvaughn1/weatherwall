#!/bin/bash
# Smoke test on an emulator: open the live wallpaper preview (which runs the
# real engine) with a few preview settings and screenshot each one.
#   ci/smoke.sh <apk> <outdir>
set -uo pipefail
apk=$1; out=$2
pkg=com.matvaughn.weatherwall
mkdir -p "$out"
adb install -r "$apk" || exit 1
adb logcat -c

shot() {   # name, then pref key=value pairs
    local name=$1; shift
    {
        echo "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>"
        echo "<map>"
        echo "  <boolean name=\"FollowLocation\" value=\"false\" />"
        # Greenwich: the emulator's clock is UTC, so "night" there is night here
        echo "  <string name=\"Latitude\">51.48</string><string name=\"Longitude\">0.0</string>"
        echo "  <string name=\"PlaceName\">Greenwich</string>"
        for kv in "$@"; do
            k=${kv%%=*}; v=${kv#*=}
            if [[ $v == true || $v == false ]]; then echo "  <boolean name=\"$k\" value=\"$v\" />"
            else echo "  <string name=\"$k\">$v</string>"; fi
        done
        echo "</map>"
    } > prefs.xml
    adb shell am force-stop $pkg
    adb push prefs.xml /data/local/tmp/prefs.xml >/dev/null
    adb shell "run-as $pkg sh -c 'mkdir -p shared_prefs && cp /data/local/tmp/prefs.xml shared_prefs/${pkg}_preferences.xml'"
    adb shell am start -a android.service.wallpaper.CHANGE_LIVE_WALLPAPER \
        --ecn android.service.wallpaper.extra.LIVE_WALLPAPER_COMPONENT $pkg/.WeatherWallpaperService >/dev/null
    sleep 25
    adb exec-out screencap -p > "$out/$name.png"
    adb shell input keyevent KEYCODE_BACK
    sleep 2
    echo "shot $name"
}

shot 1-live
shot 2-rain-day PreviewCondition=rain PreviewTime=day
shot 3-snow-night PreviewCondition=snow PreviewTime=night
shot 4-fireworks PreviewHoliday=newyear PreviewTime=night PreviewCondition=clear
shot 5-storm-dusk PreviewCondition=storm PreviewTime=dusk
shot 6-drawn-rain SceneMode=drawn PreviewCondition=rain PreviewTime=dusk

adb logcat -d > "$out/logcat.txt"
grep -E "weatherwall|AndroidRuntime|FATAL|libEGL|GLES" "$out/logcat.txt" | grep -v "^--------" | tail -80 > "$out/summary.txt"
cat "$out/summary.txt"
# fail on a crash or a shader error
! grep -qE "FATAL EXCEPTION.*|render thread failed" "$out/logcat.txt"
