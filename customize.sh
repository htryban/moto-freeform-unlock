#!/system/bin/sh
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/action.sh" 0 0 0755
set_perm "$MODPATH/enforce.sh" 0 0 0755
set_perm "$MODPATH/system/product/overlay/MotoFreeformUnlockOverlay.apk" 0 0 0644
ui_print "- Moto Freeform Unlock installed. Reboot to apply."
