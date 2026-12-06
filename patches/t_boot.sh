#!/system/bin/sh
# boot-time self-heal: disable frozen HALs, force navbar + gesture nav
LOG=/data/local/tmp/t.txt
echo "=== boot \12/04/2026 21:12:36 ===" >> \ 2>&1

mount -o remount,rw / 2>>\
printf 'TBDISABL' | dd of=/vendor/bin/hw/android.hardware.media.omx@1.0-service bs=1 count=8 conv=notrunc 2>>\
printf 'TBDISABL' | dd of=/vendor/bin/hw/android.hardware.bluetooth@1.0-service bs=1 count=8 conv=notrunc 2>>\
grep -q '^qemu.hw.mainkeys=0' /system/build.prop || echo 'qemu.hw.mainkeys=0' >> /system/build.prop
sync
mount -o remount,ro / 2>>\

(
  sleep 45
  setprop qemu.hw.mainkeys 0
  settings put secure navigation_mode 2
  cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural
  cmd overlay enable com.tb.overlay.navbar
  echo "gesture applied" >> \ 2>&1
) >/dev/null 2>&1 &