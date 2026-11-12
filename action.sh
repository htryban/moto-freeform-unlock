#!/system/bin/sh
MODDIR=${0%/*}
sh "$MODDIR/enforce.sh" restart
echo "- Done. Long-press an app icon to check for Freeform."
