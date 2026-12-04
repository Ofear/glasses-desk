#!/usr/bin/env bash
set -euo pipefail
source_dir=$(cd "$(dirname "$0")/fixture" && pwd)
dest=${1:?Pass a directory for TestPlayer.apk}
mkdir -p "$dest"
sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
tools="$sdk/build-tools/35.0.0"
platform="$sdk/platforms/android-35/android.jar"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/res/raw" "$work/classes" "$work/dex"
ffmpeg -hide_banner -loglevel error -f lavfi -i testsrc2=size=320x180:rate=12 -t 8 \
    -c:v mpeg4 -q:v 4 -pix_fmt yuv420p "$work/res/raw/sample.mp4"
"$tools/aapt2" compile --dir "$work/res" -o "$work/resources.zip"
"$tools/aapt2" link -I "$platform" --manifest "$source_dir/AndroidManifest.xml" \
    -0 mp4 -o "$work/unsigned.apk" "$work/resources.zip"
javac --release 8 -classpath "$platform" -d "$work/classes" "$source_dir/TestPlayer.java"
jar cf "$work/classes.jar" -C "$work/classes" .
"$tools/d8" --lib "$platform" --min-api 31 --output "$work/dex" "$work/classes.jar"
(cd "$work/dex" && zip -q -0 "$work/unsigned.apk" classes.dex)
"$tools/zipalign" -f 4 "$work/unsigned.apk" "$work/aligned.apk"
"$tools/apksigner" sign --ks "${ANDROID_DEBUG_KEYSTORE:-$HOME/.android/debug.keystore}" \
    --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android \
    --out "$work/TestPlayer.apk" "$work/aligned.apk"
"$tools/apksigner" verify "$work/TestPlayer.apk"
install -m 644 "$work/TestPlayer.apk" "$dest/TestPlayer.apk"
