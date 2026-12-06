# -*- coding: utf-8 -*-
"""system23-a.img -> system24-a.img

目的：做一次「减法」，把两个最可疑的用户态 HAL 先废掉，看能不能越过 12 秒。

依据（t25.txt，v4 脚本 0.3 s 一拍）：
  - 内核不 panic 了（secure 堆那条路已被两个 mtk 属性关掉）
  - 系统活到 12.3 s，dmesg 里最后几条是：
        [11.585] (0)[374:omx@1.0-service]Dump cpuinfo
        [11.592] (4)[374:omx@1.0-service][ION]ION_IOC_FREE handle is invalid. handle = 0
        [11.592] (4)[374:omx@1.0-service][ION]COMPAT_ION_IOC_FREE unlocked_ioctl fail! ret = -22.
    之后 logcat/dmesg 同时静默 —— 像是内核/console 直接冻住（WDT 硬复位，无 printk）。
  - 上一版 v3 日志里，12.004 s 还有：
        F/android.hardware.bluetooth@1.0-impl(308): Open: No Bluetooth Address!
        F/libc(308): Fatal signal 6 (SIGABRT) → init 杀掉 vendor.bluetooth-1-0

做法：把这两个 HAL 二进制的首 8 字节改坏（大小不变、只坏 ELF magic），
      它们 exec 会直接失败，init 记一条 "cannot exec"，服务就起不来了。
      - /system/vendor/bin/hw/android.hardware.media.omx@1.0-service   15,620 B
      - /system/vendor/bin/hw/android.hardware.bluetooth@1.0-service   11,632 B
"""
import os, shutil, sys, hashlib
sys.path.insert(0, r"D:\Deepseek\tools")
import androidfs as A

SRC = r"D:\Deepseek\s15\out\system23-a.img"
OUT = r"D:\Deepseek\s15\out\system24-a.img"

TARGETS = [
    "/system/vendor/bin/hw/android.hardware.media.omx@1.0-service",
    "/system/vendor/bin/hw/android.hardware.bluetooth@1.0-service",
]

if os.path.exists(OUT):
    os.remove(OUT)
print("copy ->", OUT)
shutil.copyfile(SRC, OUT)


def open_tree():
    return A.FsTree(A.RawFile(OUT))


def write_inode(t, ino, data):
    ext4 = t.fs
    bs = ext4.bs
    fd = open(OUT, "r+b")
    n = 0
    for lb, pb, cnt in ext4.iter_blocks(ino):
        b_start, b_end = lb * bs, (lb + cnt) * bs
        if b_end <= 0 or b_start >= len(data):
            continue
        s, e = max(b_start, 0), min(b_end, len(data))
        fd.seek(pb * bs + (s - b_start))
        fd.write(data[s:e])
        n += e - s
    fd.flush(); os.fsync(fd.fileno()); fd.close()
    return n


for path in TARGETS:
    t = open_tree()
    ino = t.lookup(path)
    if ino is None:
        sys.exit("MISS " + path)
    d = bytearray(ino.data() or b"")
    magic = bytes(d[:4])
    print("%-58s size=%d magic=%r" % (os.path.basename(path), len(d), magic))
    if magic != b"\x7fELF":
        print("   !! not ELF, skip")
        continue
    # 只改前 8 字节，保持大小
    d[0:8] = b"TBDISABL"
    written = write_inode(t, ino, bytes(d))
    print("   patched first 8 bytes (wrote %d)" % written)

# verify
t = open_tree()
for path in TARGETS:
    d = t.lookup(path).data()
    print("verify %-50s -> %r size=%d" % (os.path.basename(path), d[:8], len(d)))

h = hashlib.sha256(open(OUT, "rb").read()).hexdigest()
print("size", os.path.getsize(OUT), "sha256", h)
