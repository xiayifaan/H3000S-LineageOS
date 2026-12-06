# -*- coding: utf-8 -*-
import os, shutil, sys, hashlib
sys.path.insert(0, r"D:\Deepseek\tools")
import androidfs as A

BASE = r"D:\Deepseek\out10\system10-fuse2.img"
OUT  = r"D:\Deepseek\out10\system10-fuse3.img"
TGT  = "/system/vendor/ueventd.rc"

if os.path.exists(OUT):
    os.remove(OUT)
shutil.copyfile(BASE, OUT)

def tree():
    return A.FsTree(A.RawFile(OUT))

t = tree(); ino = t.lookup(TGT)
d = ino.data(); n0 = len(d)
old_line = b"# group, then they'll only see log entries for their UID."
assert len(old_line) == 57 and d.count(old_line) == 1

new_line = b"/dev/fuse 0666 root root"
new_line = new_line + b" " * (57 - len(new_line))
assert len(new_line) == 57
d2 = d.replace(old_line + b"\n", new_line + b"\n")
assert len(d2) == n0, (len(d2), n0)

bs = 4096; fd = open(OUT, "r+b")
for lb, pb, cnt in t.fs.iter_blocks(ino):
    b_start, b_end = lb*bs, (lb+cnt)*bs
    s, e = max(b_start,0), min(b_end, len(d2))
    if e <= s: continue
    fd.seek(pb*bs + (s-b_start)); fd.write(d2[s:e])
fd.flush(); os.fsync(fd.fileno()); fd.close()

v = tree().lookup(TGT).data()
print("verify size", len(v), "equal:", v == d2)
print("新行:", [l for l in v.split(b"\n") if b"fuse" in l])
print("镜像 sha256", hashlib.sha256(open(OUT,"rb").read()).hexdigest())