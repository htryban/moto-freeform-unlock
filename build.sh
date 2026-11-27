#!/bin/sh
# Builds the framework overlay APK and the LSPosed hook APK, and packages the
# KernelSU/Magisk module zip. No Gradle: plain JDK 17+, aapt/aapt2, d8, zipalign, apksigner.
#
# Tools come from PATH, or from an Android SDK (ANDROID_HOME) when not on PATH.
#   ANDROID_JAR  platform android.jar for javac/d8 (API 34+)
#   AAPT_JAR     android.jar for aapt/aapt2 linking (older aapt can't parse newer resource tables)
#   D8_JAR       d8.jar from build-tools (only needed when d8 is not on PATH)
#   KEYSTORE     signing key (generated on first build); keep it, updates must use the same key
set -eu
cd "$(dirname "$0")"

SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
if [ -d "$SDK/build-tools" ]; then
    BT="$SDK/build-tools/$(ls "$SDK/build-tools" | sort -V | tail -1)"
    PATH="$PATH:$BT"
    PLATFORM="$SDK/platforms/$(ls "$SDK/platforms" | sort -V | tail -1)/android.jar"
fi
ANDROID_JAR=${ANDROID_JAR:-${PLATFORM:-/opt/android-sdk/android-36/android.jar}}
if [ -z "${AAPT_JAR:-}" ]; then
    AAPT_JAR=$ANDROID_JAR
    [ -f /opt/android-sdk/android-11/android.jar ] && AAPT_JAR=/opt/android-sdk/android-11/android.jar
fi
D8_JAR=${D8_JAR:-/opt/android-sdk/android-16/lib/d8.jar}
KEYSTORE=${KEYSTORE:-$HOME/.android/freeformunlock.jks}
VERSION=$(sed -n 's/^version=//p' module.prop)

OUT=build
rm -rf "$OUT"
mkdir -p "$OUT/flat" "$OUT/stubs" "$OUT/classes" "$OUT/dex" \
    "$OUT/module/system/product/overlay"

if [ ! -f "$KEYSTORE" ]; then
    mkdir -p "$(dirname "$KEYSTORE")"
    keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android -alias key \
        -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Moto Freeform Unlock" >/dev/null 2>&1
fi
sign() {  # sign <in> <out>
    zipalign -f -p 4 "$1" "$1.aligned"
    apksigner sign --ks "$KEYSTORE" --ks-pass pass:android --ks-key-alias key \
        --v4-signing-enabled false --out "$2" "$1.aligned"
}

# 1. framework-res overlay (Moto freeform blocklists)
aapt2 compile --dir overlay/res -o "$OUT/flat"
aapt2 link -I "$AAPT_JAR" --manifest overlay/AndroidManifest.xml \
    -o "$OUT/overlay.apk" "$OUT"/flat/*.flat
sign "$OUT/overlay.apk" "$OUT/module/system/product/overlay/MotoFreeformUnlockOverlay.apk"

# 2. LSPosed hook APK (launcher + SystemUI); stubs are compile-only, provided at runtime.
javac -nowarn --release 17 -cp "$ANDROID_JAR" -d "$OUT/stubs" $(find app/stubs app/libxposed-api -name '*.java')
javac -Xlint:-options --release 17 -cp "$ANDROID_JAR:$OUT/stubs" -d "$OUT/classes" $(find app/src -name '*.java')
if command -v d8 >/dev/null 2>&1; then D8="d8"; else D8="java -cp $D8_JAR com.android.tools.r8.D8"; fi
$D8 --release --min-api 34 --lib "$ANDROID_JAR" --classpath "$OUT/stubs" \
    --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')
aapt2 compile --dir app/res -o "$OUT/app-res.zip"
aapt2 link -I "$AAPT_JAR" --manifest app/AndroidManifest.xml -o "$OUT/app.apk" "$OUT/app-res.zip"
(cd "$OUT/dex" && zip -q ../app.apk classes.dex)
(cd app/meta && zip -qr ../../"$OUT"/app.apk META-INF)   # java_init.list, module.prop, scope.list
sign "$OUT/app.apk" "$OUT/module/FreeformUnlock.apk"
sed -n 's/.*android:versionCode="\([0-9]*\)".*/\1/p' app/AndroidManifest.xml > "$OUT/module/app.version"

# 3. module zip
cp -r module.prop customize.sh service.sh action.sh enforce.sh install_app.sh uninstall.sh META-INF "$OUT/module/"
rm -f "moto-freeform-unlock-$VERSION.zip"
(cd "$OUT/module" && zip -qr "../../moto-freeform-unlock-$VERSION.zip" .)
echo "Built moto-freeform-unlock-$VERSION.zip"
