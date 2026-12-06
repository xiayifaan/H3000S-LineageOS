#!/system/bin/sh
mount -o rw,remount /system
cd /system/vendor/etc/init || exit 1
for f in *bluetooth*; do
  case "$f" in
    *.off) ;;
    *) mv -f "$f" "$f.off"; echo "moved $f" ;;
  esac
done
stop android.hardware.bluetooth@1.0-service 2>/dev/null
echo "--- now:"
ls | grep -i blue
setprop persist.sys.aal.function 0
echo "init.svc.bluetooth=[$(getprop init.svc.bluetooth)]"