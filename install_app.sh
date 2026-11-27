#!/system/bin/sh
# Installs the bundled LSPosed hook app for user 0 when it is missing or older
# than the copy in the module. It still has to be enabled once in LSPosed.
MODDIR=${0%/*}
PKG=com.trydent.freeformunlock.pairs
APK=$MODDIR/FreeformUnlock.apk
WANT=$(cat "$MODDIR/app.version" 2>/dev/null)
HAVE=$(dumpsys package $PKG 2>/dev/null | sed -n 's/.*versionCode=\([0-9]*\).*/\1/p' | head -n 1)

if [ -n "$WANT" ] && [ "$HAVE" = "$WANT" ]; then
    echo "- Hook app $PKG $HAVE already installed."
    exit 0
fi
TMP=/data/local/tmp/freeformunlock.apk
cp "$APK" "$TMP" && chmod 644 "$TMP"
if pm install -r --user 0 "$TMP" </dev/null; then
    echo "- Installed hook app $PKG $WANT. Enable it in LSPosed (scope: launcher + System UI)."
else
    echo "! Could not install $APK"
fi
rm -f "$TMP"
