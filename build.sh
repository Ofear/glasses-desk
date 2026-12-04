#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
root=$PWD
sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
tools="$sdk/build-tools/35.0.0"
platform="$sdk/platforms/android-35/android.jar"
cache="${XDG_CACHE_HOME:-$HOME/.cache}/small-screen/libs"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/classes" "$work/generated" "$work/dex" "$work/lib" "$cache" out
while read -r hash name url; do
    if ! echo "$hash  $cache/$name" | sha256sum --check --status 2>/dev/null; then
        curl --fail --location --retry 2 --silent --show-error "$url" -o "$work/$name.download"
        echo "$hash  $work/$name.download" | sha256sum --check --status
        install -m 0644 "$work/$name.download" "$cache/$name"
    fi
done < app/dependencies.lock
for name in adb conscrypt spake; do
    unzip -p "$cache/$name.aar" classes.jar > "$work/$name.jar"
done
for name in conscrypt spake; do
    unzip -oq "$cache/$name.aar" 'jni/*/*.so' -d "$work"
done
mv "$work/jni"/* "$work/lib"
package=io/github/muntashirakon/adb
for name in SslUtils PairingConnectionCtx AdbConnection; do
    unzip -p "$cache/adb-sources.jar" "$package/$name.java" > "$work/$name.java"
    zip -q -d "$work/adb.jar" "$package/$name.class" "$package/$name\$*.class"
done
(cd "$work" && patch --silent -p0 < "$root/app/adb-local.patch")
"$tools/aapt2" compile --dir app/res -o "$work/resources.zip"
"$tools/aapt2" link --java "$work/generated" -I "$platform" --manifest app/AndroidManifest.xml -A app/assets -o "$work/app.apk" "$work/resources.zip"
javac --release 8 -classpath "$platform:$work/*:$cache/bc.jar:$cache/annotations.jar" -d "$work/classes" app/src/org/smallview/ray/*.java "$work/generated/org/smallview/ray/R.java" "$work"/*.java
jar cf "$work/app-classes.jar" -C "$work/classes" .
"$tools/d8" --lib "$platform" --min-api 31 --output "$work/dex" "$work/app-classes.jar" "$work/adb.jar" "$work/conscrypt.jar" "$work/spake.jar" "$cache/bc.jar" "$cache/annotations.jar"
(cd "$work/dex" && zip -q -0 "$work/app.apk" classes*.dex)
(cd "$work" && zip -q -0 app.apk lib/*/*.so)
"$tools/zipalign" -P 16 -f 4 "$work/app.apk" "$work/aligned.apk"
"$tools/apksigner" sign --ks "${ANDROID_DEBUG_KEYSTORE:-$HOME/.android/debug.keystore}" --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --out "$work/SmallScreen.apk" "$work/aligned.apk"
"$tools/apksigner" verify "$work/SmallScreen.apk"
cp "$work/SmallScreen.apk" out/SmallScreen.apk
