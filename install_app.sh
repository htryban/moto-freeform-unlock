#!/system/bin/sh
# Installs the bundled LSPosed hook app for user 0 when it is missing or older
# than the copy in the module, and makes it available to every other user that
# has Moto's freeform app (such as the clone-apps user). It still has to be
# enabled once in LSPosed for each of those users.
MODDIR=${0%/*}
PKG=com.trydent.freeformunlock.pairs
FREEFORM=com.motorola.freeform
APK=$MODDIR/FreeformUnlock.apk
WANT=$(cat "$MODDIR/app.version" 2>/dev/null)
HAVE=$(dumpsys package $PKG 2>/dev/null | sed -n 's/.*versionCode=\([0-9]*\).*/\1/p' | head -n 1)

if [ -n "$WANT" ] && [ "$HAVE" = "$WANT" ]; then
    echo "- Hook app $PKG $HAVE already installed."
else
    TMP=/data/local/tmp/freeformunlock.apk
    cp "$APK" "$TMP" && chmod 644 "$TMP"
    if pm install -r --user 0 "$TMP" </dev/null; then
        echo "- Installed hook app $PKG $WANT. Enable it in LSPosed (scope: launcher, System UI, Moto Freeform)."
    else
        echo "! Could not install $APK"
    fi
    rm -f "$TMP"
fi

# Other users (clone apps): Moto's freeform app runs per user, so the hook has to be there too.
for u in $(pm list users </dev/null | sed -n 's/.*UserInfo{\([0-9]*\):.*/\1/p'); do
    [ "$u" = 0 ] && continue
    pm list packages --user "$u" $FREEFORM </dev/null | grep -qx "package:$FREEFORM" || continue
    pm list packages --user "$u" $PKG </dev/null | grep -qx "package:$PKG" && continue
    if pm install-existing --user "$u" $PKG </dev/null >/dev/null 2>&1; then
        echo "- Added hook app for user $u. Enable it in LSPosed for that user (scope: Moto Freeform)."
    fi
done
