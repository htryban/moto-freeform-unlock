#!/system/bin/sh
# Motorola's built-in compatibility list (moto_config_third_party_compatible)
# locks some resizable apps to the cover screen's shape on the unfolded screen
# and marks them non-resizable. It can be re-applied at boot, so undo it here:
# set the app's aspect ratio to Full screen and drop the non-resizable override.
APPS="com.brave.browser"

HOOK=com.trydent.freeformunlock.pairs
APK=$(pm path --user 0 $HOOK </dev/null 2>/dev/null | sed -n 's/^package://p' | head -n 1)

for app in $APPS; do
    pm list packages --user 0 "$app" </dev/null | grep -qx "package:$app" || continue
    # The reset kills the app, so only do it when the override is there.
    if dumpsys platform_compat </dev/null | grep "name=FORCE_NON_RESIZE_APP;" | grep -q "[{ ]$app=true"; then
        am compat reset FORCE_NON_RESIZE_APP "$app" </dev/null >/dev/null 2>&1
        echo "- $app: removed Motorola's non-resizable override."
    fi
    [ -n "$APK" ] || { echo "! Hook app not installed; can't set $app to Full screen."; continue; }
    OUT=$(su 1000 -c "CLASSPATH=$APK app_process /system/bin com.trydent.freeformunlock.FullScreenApps $app" </dev/null 2>&1)
    echo "$OUT"
    # An open window keeps the old value for as long as it is in recents, even
    # if its process dies, so close the app when the setting has just changed.
    case "$OUT" in
        *"set to Full screen"*) am force-stop --user 0 "$app" </dev/null >/dev/null 2>&1 ;;
    esac
done
