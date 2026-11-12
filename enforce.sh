#!/system/bin/sh
# Makes sure MotoFreeForm's hidden "is_support_game_apps" preference is true.
# With it set, MotoFreeForm skips its game and landscape-only checks when it
# builds the list of apps the launcher offers Freeform for.
#
# am output goes to /dev/null: system_server cannot write to a log file
# under /data/adb, and the call fails if it is handed one.
#
# Usage: enforce.sh [restart]   (restart = always restart freeform + launcher)

PKG=com.motorola.freeform
LAUNCHER=com.motorola.launcher3
DIR=/data/user/0/$PKG/shared_prefs
F=$DIR/${PKG}_preferences.xml
KEY=is_support_game_apps
RESTART=$1

say() { echo "- $*"; }

if grep -q "name=\"$KEY\" value=\"true\"" "$F" 2>/dev/null; then
    say "Game apps already allowed in Freeform."
else
    # Stop the app so it can't write its in-memory copy over our change.
    am force-stop $PKG </dev/null >/dev/null 2>&1
    TMP=$DIR/.freeform_unlock.tmp
    LINE="    <boolean name=\"$KEY\" value=\"true\" />"
    if [ -s "$F" ] && grep -q "<map" "$F"; then
        awk -v key="$KEY" -v line="$LINE" '
            index($0, "name=\"" key "\"") { next }
            /<map *\/>/ { print "<map>"; print line; print "</map>"; next }
            /<\/map>/   { print line }
            { print }
        ' "$F" > "$TMP"
    else
        printf '%s\n%s\n%s\n%s\n' \
            "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>" \
            "<map>" "$LINE" "</map>" > "$TMP"
    fi
    if [ -f "$F" ]; then
        # Write in place to keep the file's owner and SELinux label.
        cat "$TMP" > "$F"
    else
        mv "$TMP" "$F"
        OWNER=$(stat -c %u:%g "$DIR")
        chown "$OWNER" "$F"
        chmod 660 "$F"
        restorecon "$F"
    fi
    rm -f "$TMP"
    # Kill again in case it restarted with the old values while we wrote.
    am force-stop $PKG </dev/null >/dev/null 2>&1
    say "Enabled game apps in Freeform."
    RESTART=restart
fi

if [ "$RESTART" = restart ]; then
    # The launcher caches the supported-app list; restart it to re-query.
    am force-stop $PKG </dev/null >/dev/null 2>&1
    am force-stop $LAUNCHER </dev/null >/dev/null 2>&1
    say "Restarted Moto freeform service and launcher."
fi
