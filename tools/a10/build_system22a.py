# -*- coding: utf-8 -*-
"""system21-a.img -> system22-a.img

目的：关掉 MTK 视频解码器的「安全播放」路径。

依据（来自 system21 的 dmesg）：
    tz_service_call ← KREE_TeeServiceCall ← KREE_AllocSecurechunkmemWithTag
    ← ion_sec_heap_allocate ← __ion_alloc ← ion_ioctl      PID 795 "NDK MediaCodec_"
    → die → ipanic_die → emergency_restart

即：某个解码器初始化时去申请 ion 的 secure 堆（走 TEE 的 SMC），
我们的 TEE 这条链不通，kernel 直接 data abort 复位。

libMtkOmxVdecEx.so / libMtkOmxVenc.so 里有这两个属性：
    ro.mtk_sec_video_path_support
    ro.mtk_trustonic_tee_support
两个都置 0，让它走非安全路径。

改动（都是「整行等长替换」，不动文件长度）：
    /system/vendor/build.prop  line 34  "# ADDITIONAL VENDOR BUILD PROPERTIES"
                                  -> "ro.mtk_sec_video_path_support=0   "
    /system/build.prop         line 129 "dalvik.vm.lockprof.threshold=500"
                                  -> "ro.mtk_trustonic_tee_support=0 "
"""
import os, shutil, sys
sys.path.insert(0, r"D:\Deepseek\tools")
import androidfs as A

SRC = r"D:\Deepseek\s15\out\system21-a.img"
OUT = r"D:\Deepseek\s15\out\system22-a.img"

EDITS = [
    ("/system/vendor/build.prop",
     b"# ADDITIONAL VENDOR BUILD PROPERTIES",
     b"ro.mtk_sec_video_path_support=0"),
    ("/system/build.prop",
     b"dalvik.vm.lockprof.threshold=500",
     b"ro.mtk_trustonic_tee_support=0"),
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
    for lb, pb, cnt in ext4.iter_blocks(ino):
        b_start, b_end = lb * bs, (lb + cnt) * bs
        if b_end <= 0 or b_start >= len(data):
            continue
        s, e = max(b_start, 0), min(b_end, len(data))
        fd.seek(pb * bs + (s - b_start))
        fd.write(data[s:e])
    fd.flush(); os.fsync(fd.fileno()); fd.close()


def patch(path, old_line, new_key):
    t = open_tree()
    ino = t.lookup(path)
    if ino is None:
        sys.exit("MISS " + path)
    d = ino.data() or b""
    if d.count(old_line) != 1:
        sys.exit("%s: old_line count=%d" % (path, d.count(old_line)))
    assert len(new_key) <= len(old_line), (len(new_key), len(old_line))
    new_line = new_key + b" " * (len(old_line) - len(new_key))
    d2 = d.replace(old_line, new_line)
    assert len(d2) == len(d), (len(d), len(d2))
    write_inode(t, ino, d2)
    print("%s : %r -> %r (pad %d)" % (path, old_line[:40], new_key,
                                      len(old_line) - len(new_key)))
    return len(d2)


for path, old_line, new_key in EDITS:
    patch(path, old_line, new_key)

# verify
t = open_tree()
for path, old_line, new_key in EDITS:
    s = (t.lookup(path).data() or b"").decode("utf-8", "replace")
    hit = [ln for ln in s.splitlines() if ln.startswith(new_key.decode())]
    print("verify", path, "->", hit)
