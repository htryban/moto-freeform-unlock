#!/system/bin/sh
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/action.sh" 0 0 0755
set_perm "$MODPATH/enforce.sh" 0 0 0755
set_perm "$MODPATH/install_app.sh" 0 0 0755
set_perm "$MODPATH/fullscreen_apps.sh" 0 0 0755
set_perm "$MODPATH/uninstall.sh" 0 0 0755
set_perm "$MODPATH/FreeformUnlock.apk" 0 0 0644
if [ "$(getprop sys.boot_completed)" = 1 ]; then
    sh "$MODPATH/install_app.sh" | while read -r l; do ui_print "$l"; done
fi
ui_print "- Enable \"Moto Freeform Tweaks\" in LSPosed (scope: Moto launcher,"
ui_print "  System UI and Moto Freeform),"
ui_print "  then reboot."
