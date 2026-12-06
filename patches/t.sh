#!/system/bin/sh
# t.sh v4 — 0.3 秒一拍，专抓"最后一秒"
#   system23-a 的 on post-fs-data 调 /data/local/tmp/t.sh
#
# v3 的教训：一轮里 dmesg 全量+logcat 全量太慢（每轮 ~1.3 s），
# 于是死机前最后那一秒根本没落盘。v4 改成：
#   - 每 0.3 s 一拍，只写"轻量"内容（uptime/最近进程/最近 logcat 20 行/dmesg 尾 40 行）
#   - 每 10 拍（约 3 s）插一次"重量"内容（全量 logcat 尾 300 行）
#   - 一直写同一个文件，chmod 0666，随时 sync

LOG=/data/local/tmp/t.txt

{
  echo "===== start $(date) uptime=$(cut -d. -f1 /proc/uptime)s ====="
  echo "cmdline=$(cat /proc/cmdline 2>/dev/null)"
  echo "props: sec_video=$(getprop ro.mtk_sec_video_path_support) trustonic=$(getprop ro.mtk_trustonic_tee_support)"
} > "$LOG" 2>&1
chmod 0666 "$LOG" 2>/dev/null
sync

light() {
  {
    echo "~~ $(cut -d. -f2 /proc/uptime | cut -c1-3) x$1 bc=$(getprop sys.boot_completed) anim=$(getprop init.svc.bootanim)"
    echo "   svc: $(getprop init.svc.system_server)/$(getprop init.svc.zygote)/$(getprop init.svc.audioserver)/$(getprop init.svc.media)/$(getprop init.svc.surfaceflinger)"
    echo "   log:"
    logcat -b main -b system -b crash -d -v time -t 20 2>&1 | sed 's/^/     /'
    echo "   dmesg:"
    dmesg 2>/dev/null | tail -40 | sed 's/^/     /'
  } >> "$LOG" 2>&1
  chmod 0666 "$LOG" 2>/dev/null
  sync
}

heavy() {
  {
    echo "### heavy x$1"
    logcat -b all -d -v time -t 300 2>&1 | sed 's/^/     /'
    echo "### ps"
    ps -A 2>/dev/null | sed 's/^/     /'
  } >> "$LOG" 2>&1
  chmod 0666 "$LOG" 2>/dev/null
  sync
}

(
  i=0
  while [ $i -lt 300 ]; do
    i=$((i + 1))
    light $i
    if [ $((i % 10)) -eq 1 ]; then heavy $i; fi
    sleep 0.3
  done
) &

exit 0
