# -*- coding: utf-8 -*-
import os, shutil, sys, hashlib
sys.path.insert(0, r"D:\Deepseek\tools")
import androidfs as A

BASE = r"D:\Deepseek\out10\system10-fuse.img"
GSI  = r"D:\Deepseek\work\gsi17\gsi17.raw"
OUT  = r"D:\Deepseek\out10\system10-fuse2.img"
TGT  = "/system/bin/sdcard"

gb = A.FsTree(A.SparseMap(GSI)).lookup(TGT).data()
print("gsi len", len(gb), "tail16", gb[-16:].hex())
print("dropped 8 bytes:", gb[29096:29104].hex(), "all zero:", set(gb[29096:29104]) == {0})

if os.path.exists(OUT):
    os.remove(OUT)
shutil.copyfile(BASE, OUT)
print("copy ->", os.path.getsize(OUT))

t = A.FsTree(A.RawFile(OUT)); ino = t.lookup(TGT)
old = ino.data(); n0 = len(old)
print("our sdcard", n0)
payload = gb[:n0]
print("payload len", len(payload), "tail8 allzero:", set(payload[-8:]) == {0})

bs = 4096; fd = open(OUT, "r+b"); written = 0
for lb, pb, cnt in t.fs.iter_blocks(ino):
    b_start, b_end = lb*bs, (lb+cnt)*bs
    s, e = max(b_start,0), min(b_end, len(payload))
    if e <= s:
        continue
    fd.seek(pb*bs + (s-b_start)); fd.write(payload[s:e]); written += e-s
fd.flush(); os.fsync(fd.fileno()); fd.close()
print("written", written)

chk = A.FsTree(A.RawFile(OUT)).lookup(TGT).data()
print("verify len", len(chk), "equal:", chk == payload)
print("镜像 sha256", hashlib.sha256(open(OUT,"rb").read()).hexdigest())