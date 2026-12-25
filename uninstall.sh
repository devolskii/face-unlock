#!/bin/sh
# Needs Developer options > Rooted debugging. Reboot the phone afterwards.
set -e
adb root; sleep 3; adb wait-for-device
[ "$(adb shell id -u)" = 0 ] || { echo "Turn on Rooted debugging first"; exit 1; }
adb shell 'mount -o remount,rw / && rm -rf /system/priv-app/FaceUnlock && rm -f /system/etc/permissions/privapp-permissions-local.faceunlock.xml /system/addon.d/71-face-unlock.sh; sync; mount -o remount,ro /'
