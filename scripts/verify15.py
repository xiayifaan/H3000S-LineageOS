#!/usr/bin/env python3
"""Verify the patched image: content, metadata preservation, fs bookkeeping."""
import hashlib
import os
import struct
import sys
import tarfile

sys.path.insert(0, r"D:\Deepseek\s15")
from ext4patch import Ext4

BASE = r"D:\Deepseek\酷安@小六六_小小六的lineageos15.1，基于小米平板3\system.img"
NEW = r"D:\Deepseek\s15\out\system15-fix1.img"
MODS = r"D:\Deepseek\out\restore\cache-mods.img"

ok = bad = 0

def chk(cond, msg):
    global ok, bad
    if cond:
        ok += 1
    else:
        bad += 1
        print("  FAIL", msg)

base = Ext4(BASE)
new = Ext4(NEW)

tf = tarfile.open(MODS, "r")
for m in tf.getmembers():
    if not m.isfile():
        continue
    ino = new.lookup(m.name)
    chk(ino is not None, "missing " + m.name)
    if ino is None:
        continue
    got = new.read_file(ino)
    want = tf.extractfile(m).read()
    chk(hashlib.sha256(got).hexdigest() == hashlib.sha256(want).hexdigest(),
        "content %s (%d vs %d)" % (m.name, len(got), len(want)))

for p, size in [("vendor/lib/libbt-vendor.so", 13844),
                ("priv-app/Snap/Snap.apk", 5409683),
                ("priv-app/Recorder/Recorder.apk", 1336469)]:
    ino = new.lookup(p)
    chk(ino is not None, "missing " + p)
    if ino:
        chk(len(new.read_file(ino)) == size, "size %s" % p)
chk(new.lookup("vendor/etc/init/android.hardware.bluetooth@1.0-service.rc") is None, "bt rc still present")
chk(new.lookup("vendor/etc/init/android.hardware.bluetooth@1.0-service.rc.off") is not None, "bt rc.off missing")
bp = new.read_file(new.lookup("build.prop")).decode("utf-8", "replace")
for k, v in [("ro.btconfig.chip", "MT6630"), ("ro.btconfig.vendor", "mtk"),
             ("persist.sys.aal.function", "0"), ("wifi.interface", "wlan0")]:
    chk((k + "=" + v) in bp, "build.prop %s=%s" % (k, v))

# untouched files must be byte-identical down to the inode (xattrs live there)
paths = ["bin/sh", "bin/app_process64", "lib64/libc.so", "framework/arm64/boot.art",
         "framework/framework.jar", "etc/ld.config.txt", "vendor/lib64/egl/libEGL_mtk.so",
         "bin/surfaceflinger", "lib64/libEGL.so", "priv-app/Trebuchet/Trebuchet.apk"]
for p in paths:
    ib, inw = base.lookup(p), new.lookup(p)
    chk(ib is not None and inw is not None, "lookup " + p)
    if not (ib and inw):
        continue
    same = base.rd(base.inode_off(ib), base.isz) == new.rd(new.inode_off(inw), new.isz)
    chk(same, "inode unchanged " + p)

sb = new.sb
free_blocks = struct.unpack_from("<I", sb, 12)[0]
free_inodes = struct.unpack_from("<I", sb, 16)[0]
used_by_bitmap = 0
for g in range(new.ngroups):
    D = new.gd(g)
    bm = new.blk(D["blkbm"])
    cnt = sum(bin(b).count("1") for b in bm)
    used_by_bitmap += cnt
    chk(D["freeb"] + cnt == min(new.bpg, new.blocks - new.first_data - g * new.bpg),
        "group %d free/used mismatch (%d+%d)" % (g, D["freeb"], cnt))
chk(new.blocks - used_by_bitmap == free_blocks,
    "superblock free_blocks %d vs bitmap %d" % (free_blocks, new.blocks - used_by_bitmap))
print("free_blocks=%d free_inodes=%d (base free=%d/%d)" % (
    free_blocks, free_inodes, struct.unpack_from("<I", base.sb, 12)[0], struct.unpack_from("<I", base.sb, 16)[0]))

print("checks ok=%d bad=%d" % (ok, bad))
print("RESULT:", "OK" if bad == 0 else "FAILED")
