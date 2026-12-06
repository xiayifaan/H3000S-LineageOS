# -*- coding: utf-8 -*-
"""生成 system10-fuse.img：让 sdcard 守护进程走 FUSE 而不是 sdcardfs

依据：logcat 里 sdcard 自己打印 "Device explicitly enabled sdcardfs"，
即使 ro.sys.sdcardfs 已经是 "fals" —— 说明它只认字面量 "false"。
做法：把 ro.sys.sdcardfs=true 改成 =false（+1 字节），
      同时把一个空行 "\n\n" 收成 "\n"（-1 字节），保持文件长度不变。
"""
import os, shutil, sys, hashlib
sys.path.insert(0, r"D:\Deepseek\tools")
import androidfs as A

SRC = r"D:\Deepseek\out10\system10-ok.img"
OUT = r"D:\Deepseek\out10\system10-fuse.img"
PROP = "/system/build.prop"
OLD = b"ro.sys.sdcardfs=true"
NEW = b"ro.sys.sdcardfs=false"

if os.path.exists(OUT):
    os.remove(OUT)
shutil.copyfile(SRC, OUT)
print("copy ->", OUT, os.path.getsize(OUT))

def tree():
    return A.FsTree(A.RawFile(OUT))

def write_inode(t, ino, data):
    ext4 = t.fs; bs = ext4.bs
    fd = open(OUT, "r+b"); n = 0
    for lb, pb, cnt in ext4.iter_blocks(ino):
        b_start, b_end = lb*bs, (lb+cnt)*bs
        if b_end <= 0 or b_start >= len(data):
            continue
        s, e = max(b_start,0), min(b_end,len(data))
        fd.seek(pb*bs + (s-b_start)); fd.write(data[s:e]); n += e-s
    fd.flush(); os.fsync(fd.fileno()); fd.close()
    return n

t = tree(); ino = t.lookup(PROP)
d = ino.data()
n0 = len(d)
print("build.prop", n0, "bytes; hit old:", d.count(OLD))
if d.count(OLD) != 1:
    sys.exit("命中次数不是 1")
if b"\n\n" not in d:
    sys.exit("没有空行可压缩，换方案")
i = d.index(b"\n\n")
d2 = d[:i] + b"\n" + d[i+2:]          # -1 字节
d2 = d2.replace(OLD, NEW)             # +1 字节
if len(d2) != n0:
    sys.exit("长度不一致 %d != %d" % (len(d2), n0))
write_inode(t, ino, d2)

t = tree(); v = t.lookup(PROP).data()
line = [l for l in v.split(b"\n") if b"ro.sys.sdcardfs" in l]
print("verify size", len(v), "line:", line)
print("sha256", hashlib.sha256(open(OUT,"rb").read()).hexdigest())