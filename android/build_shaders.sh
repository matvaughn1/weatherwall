#!/bin/bash
# Turn the wallpaper's shaders (../shaders, Vulkan-style GLSL 440) into
# GLSL ES 3.00 for the Android live wallpaper, using Qt's qsb.
# The uniform block comes out as a struct with a generated name (_54 …);
# rename it to "ubuf" so the app can look uniforms up as "ubuf.<name>".
# The results are committed, so building the APK doesn't need Qt.
#   QSB=/path/to/qsb ./build_shaders.sh
set -euo pipefail
cd "$(dirname "$0")"
QSB="${QSB:-/usr/lib/qt6/bin/qsb}"
out=app/src/main/assets/shaders
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
mkdir -p "$out"
for s in sky clouds village patio photo glass; do
    sed -e '/\/\/#include common.glsl/{r ../shaders/common.glsl' -e 'd}' "../shaders/$s.frag" > "$tmp/$s.frag"
    "$QSB" --glsl "300es" -o "$tmp/$s.qsb" "$tmp/$s.frag"
    "$QSB" -x glsl,300es -o "$tmp/$s.es.frag" "$tmp/$s.qsb"
    inst=$(sed -n 's/^uniform buf \(_[0-9]*\);$/\1/p' "$tmp/$s.es.frag")
    [[ -n "$inst" ]] || { echo "$s: no uniform block found" >&2; exit 1; }
    sed -e "s/^uniform buf $inst;/uniform buf ubuf;/" -e "s/\b$inst\./ubuf./g" "$tmp/$s.es.frag" > "$out/$s.frag"
done
echo "shaders -> $out"
