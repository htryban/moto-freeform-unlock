#!/system/bin/sh
MODDIR=${0%/*}
LOG=$MODDIR/last_run.log

until [ "$(getprop sys.boot_completed)" = 1 ]; do
    sleep 5
done

# Install or update the bundled LSPosed hook app (user 0 only).
sh "$MODDIR/install_app.sh" > "$LOG" 2>&1

# The preference lives in credential-encrypted storage, so wait until the
# user has unlocked the phone after boot, not just for boot_completed.
until [ "$(getprop sys.user.0.ce_available)" = true ]; do
    sleep 5
done
sleep 5

sh "$MODDIR/enforce.sh" >> "$LOG" 2>&1

# Motorola applies its compatibility list in the background after boot, so
# check once now and once more after it has had time to finish.
sh "$MODDIR/fullscreen_apps.sh" >> "$LOG" 2>&1
sleep 60
sh "$MODDIR/fullscreen_apps.sh" >> "$LOG" 2>&1
