#!/system/bin/sh
MODDIR=${0%/*}

# The preference lives in credential-encrypted storage, so wait until the
# user has unlocked the phone after boot, not just for boot_completed.
until [ "$(getprop sys.boot_completed)" = 1 ] && \
      [ "$(getprop sys.user.0.ce_available)" = true ]; do
    sleep 5
done
sleep 5

sh "$MODDIR/enforce.sh" > "$MODDIR/last_run.log" 2>&1
