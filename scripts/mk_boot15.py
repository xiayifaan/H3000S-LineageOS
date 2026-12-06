#!/usr/bin/env python3
"""Make a debug boot for the 15.1 port out of the known-good h3000s 15.1 boot.

Base: out/boot-h3000s-btclean.img (LOS 15.1 kernel 3.18.119 + the ramdisk that
already boots this tablet, including the eglpatch payload that installs the BBK
graphics/audio/BT blobs into /system on first boot).

Only two things are changed, both in the ramdisk's prop files:
  * persist.sys.usb.config = adb      (btclean ships mtp,adb; adb alone is
    enough and keeps the 8.1 USB gadget simple)
  * ro.adb.secure = 0                (a freshly wiped /data has no adb keys, so
    secure adb would refuse every host)
  * persist.sys.root_access = 3      (lets `adb root` work for field debugging)
"""
import gzip
import struct
import sys

sys.path.insert(0, r"D:\Deepseek\tools")
from mk_installer14 import parse_cpio, emit_cpio

BASE = r"D:\Deepseek\out\boot-h3000s-btclean.img"
PROPS = {
    "persist.sys.usb.config": "adb",
    "ro.adb.secure": "0",
    "persist.sys.root_access": "3",
}


def patch(text):
    seen = set()
    out = []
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
    return txt + "\n" if text.endswith("\n") else txt


def main():
    src = sys.argv[1] if len(sys.argv) > 1 else BASE
    dst = sys.argv[2] if len(sys.argv) > 2 else r"D:\Deepseek\out\flash15\boot15.img"

    d = open(src, "rb").read()
    assert d[:8] == b"ANDROID!", "not a boot image"
    ks, ka, rs, ra, ss, sa, tags, page = struct.unpack_from("<8I", d, 8)
    off = page + (ks + page - 1) // page * page
    rd = d[off:off + rs]
    gz = rd[:2] == b"\x1f\x8b"
    ents = parse_cpio(gzip.decompress(rd) if gz else rd)

    touched = []
    for e in ents:
        if e["name"] in ("default.prop", "prop.default"):
            e["body"] = patch(e["body"].decode("utf-8", "replace")).encode("utf-8")
            touched.append(e["name"])
    if not touched:
        raise SystemExit("no prop file in ramdisk")

    blob = emit_cpio(ents, max(e["ino"] for e in ents) + 10)
    new_rd = gzip.compress(blob, 9, mtime=0)
    pad = lambda n: b"\x00" * ((page - n % page) % page)
    hdr = bytearray(d[:page])
    struct.pack_into("<I", hdr, 16, len(new_rd))
    out = bytearray(hdr) + d[page:page + ks] + pad(ks) + new_rd + pad(len(new_rd))
    if ss:
        so = page + ((ks + page - 1) // page + (rs + page - 1) // page) * page
        out += d[so:so + ss] + pad(ss)
    tail = page + ((ks + page - 1) // page + (rs + page - 1) // page
                   + (ss + page - 1) // page) * page
    if tail < len(d):
        out += d[tail:]
    open(dst, "wb").write(bytes(out))
    print("wrote %s (%d bytes, ramdisk %d -> %d), patched %s"
          % (dst, len(out), rs, len(new_rd), touched))

    # verify round-trip
    v = open(dst, "rb").read()
    vk, _, vr, _ = struct.unpack_from("<4I", v, 8)
    vrd = v[page + (vk + page - 1) // page * page:][:vr]
    if vrd[:2] == b"\x1f\x8b":
        vrd = gzip.decompress(vrd)
    ve = {e["name"]: e["body"].decode("utf-8", "replace") for e in parse_cpio(vrd)}
    for k, want in PROPS.items():
        ok = any(ln.strip() == "%s=%s" % (k, want) for ln in ve.get("prop.default", "").splitlines())
        print("  %-28s %s" % (k + "=" + want, "OK" if ok else "MISSING"))


if __name__ == "__main__":
    main()
