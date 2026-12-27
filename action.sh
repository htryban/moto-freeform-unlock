#!/system/bin/sh
MODDIR=${0%/*}
sh "$MODDIR/enforce.sh" restart
sh "$MODDIR/fullscreen_apps.sh"
echo "- Done. Long-press an app icon to check for Freeform."
