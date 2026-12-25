#!/bin/sh
# Needs Developer options > Rooted debugging. Reboot the phone afterwards.
set -e
cd "$(dirname "$0")/files"
# check everything is here before touching the phone
for f in FaceUnlock.apk privapp-permissions-local.faceunlock.xml 71-face-unlock.sh; do
  [ -s "$f" ] || { echo "Missing files/$f. Download the release zip, or run build.sh first."; exit 1; }
done
adb root; sleep 3; adb wait-for-device
[ "$(adb shell id -u)" = 0 ] || { echo "Turn on Rooted debugging first"; exit 1; }
adb shell 'mount -o remount,rw / && mkdir -p /system/priv-app/FaceUnlock'
# permission file first: a privileged app without it stops the phone from booting
adb push privapp-permissions-local.faceunlock.xml /system/etc/permissions/
adb push 71-face-unlock.sh /system/addon.d/
adb push FaceUnlock.apk /system/priv-app/FaceUnlock/
adb shell 'cd /system && F="etc/permissions/privapp-permissions-local.faceunlock.xml addon.d/71-face-unlock.sh priv-app/FaceUnlock priv-app/FaceUnlock/FaceUnlock.apk"
chown root:root $F && chmod 644 etc/permissions/privapp-permissions-local.faceunlock.xml priv-app/FaceUnlock/FaceUnlock.apk && chmod 755 priv-app/FaceUnlock addon.d/71-face-unlock.sh
restorecon -R $F; sync; mount -o remount,ro /; ls -ldZ $F; sha256sum etc/permissions/privapp-permissions-local.faceunlock.xml priv-app/FaceUnlock/FaceUnlock.apk'
sha256sum privapp-permissions-local.faceunlock.xml FaceUnlock.apk
