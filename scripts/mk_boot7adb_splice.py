#!/usr/bin/env python3
"""Build boot7-adb.img by splicing a patched ramdisk into the stock 7.0 boot.img.

Keeps every other byte (kernel, second, dtb, header) at its original place:
only the ramdisk region is overwritten in place and ramdisk_size is updated.
New ramdisk must not be larger than the stock one.
"""
import gzip
import hashlib
import os
import struct
import sys

sys.path.insert(0, r"D:\Deepseek\tools")
from mk_installer14 import parse_cpio, emit_cpio

SRC = r"D:\Deepseek\步步高家教机原厂救砖包-a7\boot.img"
DST = r"D:\Deepseek\out7\boot7-adb.img"

PROPS = {
    "persist.service.adb.enable": "1",
    "persist.adb.notify": "1",
    "ro.adb.secure": "0",
    "persist.sys.usb.config": "mtp,adb",
    "ro.debuggable": "1",
    "persist.sys.developer": "1",
}

ADB_SH = b"""#!/system/bin/sh
i=0
while [ $i -lt 90 ]; do
    [ "$(getprop sys.boot_completed)" = "1" ] && break
    sleep 2
    i=$((i+1))
done
sleep 3
settings put global development_settings_enabled 1
settings put global adb_enabled 1
settings put secure adb_enabled 1
setprop persist.service.adb.enable 1
setprop persist.adb.notify 1
setprop persist.sys.usb.config mtp,adb
setprop persist.sys.developer 1
echo "adb_on: adb enabled"
"""

INIT_BLOCK = b"""
# --- injected: adb on boot ---
service adbon /sbin/adb_on.sh
    class late_start
    user root
    group root
    oneshot

on property:sys.boot_completed=1
    start adbon
# --- end injected ---
"""


def patch_prop(text):
    seen, out = set(), []
    for ln in text.splitlines():
        s = ln.strip()
        if s and not s.startswith("#") and "=" in s:
            k = s.split("=", 1)[0].strip()
            if k in PROPS:
                out.append("%s=%s" % (k, PROPS[k]))
                seen.add(k)
                continue
        out.append(ln)
    for k, v in PROPS.items():
        if k not in seen:
            out.append("%s=%s" % (k, v))
    txt = "\n".join(out)
    return (txt + "\n") if text.endswith("\n") else txt


def main():
    d = bytearray(open(SRC, "rb").read())
    assert bytes(d[:8]) == b"ANDROID!", bytes(d[:8])
    ks, ka, rs, ra, ss, sa, tags, page = struct.unpack_from("<8I", d, 8)
    off = page + (ks + page - 1) // page * page
    rd = bytes(d[off:off + rs])
    gz = rd[:2] == b"\x1f\x8b"
    ents = parse_cpio(gzip.decompress(rd) if gz else rd)
    print("kernel %d ramdisk %d (at 0x%x) second %d page %d cpio %d"
          % (ks, rs, off, ss, page, len(ents)))

    touched = []
    for e in ents:
        if e["name"] in ("default.prop", "prop.default"):
            e["body"] = patch_prop(e["body"].decode("utf-8", "replace")).encode()
            touched.append(e["name"])
        elif e["name"] == "init.rc" and b"adbon" not in e["body"]:
            b = e["body"] + (b"" if e["body"].endswith(b"\n") else b"\n")
            e["body"] = b + INIT_BLOCK
            touched.append("init.rc")
    ents = [e for e in ents if e["name"] != "sbin/adb_on.sh"]
    ents.append(dict(ino=0, mode=0o100755, uid=0, gid=0, nlink=1, mtime=0,
                     body=ADB_SH, devmajor=0, devminor=0,
                     rdevmaj=0, rdevmin=0, name="sbin/adb_on.sh"))
    blob = emit_cpio(ents, max(e["ino"] for e in ents) + 10)
    new_rd = gzip.compress(blob, 9, mtime=0)
    print("patched:", touched, "ramdisk", rs, "->", len(new_rd))
    if len(new_rd) > rs:
        raise SystemExit("new ramdisk too big: %d > %d" % (len(new_rd), rs))

    out = bytearray(d)
    out[off:off + rs] = new_rd + b"\x00" * (rs - len(new_rd))
    struct.pack_into("<I", out, 16, len(new_rd))
    os.makedirs(os.path.dirname(DST), exist_ok=True)
    open(DST, "wb").write(bytes(out))
    print("wrote", DST, len(out), hashlib.sha256(bytes(out)).hexdigest())

    v = open(DST, "rb").read()
    vk, _, vr, _ = struct.unpack_from("<4I", v, 8)
    voff = page + (vk + page - 1) // page * page
    vrd = v[voff:voff + vr]
    if vrd[:2] == b"\x1f\x8b":
        vrd = gzip.decompress(vrd)
    ve = parse_cpio(vrd)
    names = {e["name"] for e in ve}
    print("verify: entries %d init.rc=%s adb_on=%s" %
          (len(ve), "init.rc" in names, "sbin/adb_on.sh" in names))
    for e in ve:
        if e["name"] == "default.prop":
            print("default.prop:", [l for l in e["body"].decode("utf-8", "replace").splitlines()
                                    if "adb" in l or "usb.config" in l])
        if e["name"] == "init.rc":
            i = e["body"].find(b"adbon")
            print("init.rc block:", e["body"][i - 30:i + 120].decode("utf-8", "replace"))


if __name__ == "__main__":
    main()
