#!/usr/bin/env python3
"""Fix the已知缺陷 of the 小六六 15.1 port, producing a new payload tar.

Naming rule (user): one short suffix, never overwrite.
    in : out/flash15/system15.tar
    out: out/flash15/system15-libfix.tar

What is wrong with the port (measured on the device 2026-11-21)
--------------------------------------------------------------
1. bitness of vendor libs is mixed: 30 32-bit libs sit in lib64/ and two 64-bit
   libs sit in lib/.  Consequences:
     * audio HAL: "dlopen failed: /system/vendor/lib/hw/audio.primary.mt8173.so
       is 64-bit instead of 32-bit"
     * BT HAL (64-bit service) cannot load the 32-bit libbt-vendor.so and the
       stack then aborts in hci_layer_android.cc:78 -> framework crash loop ->
       system_server restarts -> WiFi "Can't find service: wifi"
2. Bluetooth cannot be repaired: there is no 64-bit MTK libbt-vendor.so in any
   package we own (BBK 7.0 ships 32-bit only, cappu's 64-bit one is Broadcom).
   So BT is made fail-safe: drop the HAL service rc and keep it off.
3. Snap (camera) and Recorder were deleted from the port; copy them back.

What this script does
---------------------
* drop  vendor/etc/init/android.hardware.bluetooth@1.0-service.rc   (BT fail-safe)
* add   vendor/lib/libbt-vendor.so            <- copy of the 32-bit one in lib64
* fix   vendor/lib/hw/audio.primary.mt8173.so <- 32-bit copy (was 64-bit)
* add   vendor/lib64/hw/audio.primary.mt8173.so <- cappu 8.1 ELF64 build
* add   vendor/lib/hw/{memtrack,sensors}.mt8173.so <- 32-bit copies from lib64
* add   priv-app/Snap/Snap.apk, priv-app/Recorder/Recorder.apk  (from cappu OTA)
"""
import io
import os
import sys
import tarfile
import zipfile

SRC = r"D:\Deepseek\out\flash15\system15.tar"
OUT = r"D:\Deepseek\out\flash15\system15-libfix.tar"
CAPPU_VENDOR = r"D:\Deepseek\work\cappu-vendor.img"
CAPPU_ZIP = (r"D:\Deepseek\酷安@用户名1年只允许修改壹次的小米平板3lin15.1"
             r"\lineage-15.1-20260823-UNOFFICIAL-cappu.zip")
MTIME = 1700000000

DROP = {
    "vendor/etc/init/android.hardware.bluetooth@1.0-service.rc",
}

# target path in the new tar -> (source image, path inside that image)
# ELF class verified: lib/ = ELF32, lib64/ = ELF64
STOCK_SYS = r"D:\Deepseek\步步高家教机原厂救砖包-a7\system.img"
EXTERNAL = {
    # 32-bit MTK BT vendor lib (the port only had it, wrongly, in lib64)
    "vendor/lib/libbt-vendor.so":                  (STOCK_SYS, "/vendor/lib/libbt-vendor.so", True),
    # 32-bit side of the 32/64 pairs that the port misplaced
    "vendor/lib/hw/memtrack.mt8173.so":            (STOCK_SYS, "/vendor/lib/hw/memtrack.mt8173.so", True),
    "vendor/lib/hw/sensors.mt8173.so":             (STOCK_SYS, "/vendor/lib/hw/sensors.mt8173.so", True),
    # audio HAL: keep the cappu 8.1 pair (32-bit + 64-bit, same build)
    "vendor/lib/hw/audio.primary.mt8173.so":       (CAPPU_VENDOR, "/lib/hw/audio.primary.mt8173.so", False),
    "vendor/lib64/hw/audio.primary.mt8173.so":     (CAPPU_VENDOR, "/lib64/hw/audio.primary.mt8173.so", False),
}

# path inside the cappu 15.1 system image -> target path in the new tar
CAPPU_SYS = r"D:\Deepseek\work\cappu-system.img"
APKS = {
    "/priv-app/Snap/Snap.apk": "priv-app/Snap/Snap.apk",
    "/priv-app/Recorder/Recorder.apk": "priv-app/Recorder/Recorder.apk",
}


def main():
    if not os.path.exists(SRC):
        raise SystemExit("missing input: %s" % SRC)
    sys.path.insert(0, r"D:\Deepseek\tools")
    import androidfs as A

    wanted = set(EXTERNAL) | set(APKS.values())

    written = set()
    n_in = n_out = 0
    with tarfile.open(SRC, "r") as tin, tarfile.open(OUT, "w", format=tarfile.GNU_FORMAT) as tout:
        for m in tin:
            n_in += 1
            name = m.name
            if name in DROP:
                print("drop:", name)
                continue
            if name in wanted:
                written.add(name)
                print("replace later:", name)
                continue
            data = None
            if m.isfile():
                f = tin.extractfile(m)
                data = f.read() if f else b""
            ti = tarfile.TarInfo(name)
            ti.mtime = m.mtime
            ti.mode = m.mode
            ti.uid = m.uid
            ti.gid = m.gid
            ti.uname = m.uname
            ti.gname = m.gname
            if m.isdir():
                ti.type = tarfile.DIRTYPE
                tout.addfile(ti)
            elif m.issym():
                ti.type = tarfile.SYMTYPE
                ti.linkname = m.linkname
                tout.addfile(ti)
            elif m.islnk():
                ti.type = tarfile.LNKTYPE
                ti.linkname = m.linkname
                tout.addfile(ti)
            else:
                ti.size = len(data or b"")
                tout.addfile(ti, io.BytesIO(data or b""))
            n_out += 1

        # blobs taken from the stock 7.0 image / the cappu 15.1 vendor image
        trees = {}
        for dst, (img, path, sparse) in EXTERNAL.items():
            if img not in trees:
                dev = A.SparseMap(img) if sparse else A.RawFile(img)
                trees[img] = A.FsTree(dev)
            node = trees[img].lookup(path)
            if not node:
                print("!! not found:", img, path)
                continue
            blob = node.data()
            ti = tarfile.TarInfo(dst)
            ti.mtime = MTIME
            ti.mode = 0o644
            ti.uid = ti.gid = 0
            ti.size = len(blob)
            tout.addfile(ti, io.BytesIO(blob))
            print("add %-44s %8d (%s %s)" % (dst, len(blob), os.path.basename(img), path))
            n_out += 1

        # Snap / Recorder, from the cappu 15.1 system image
        csys = A.FsTree(A.RawFile(CAPPU_SYS))
        for arc, dst in APKS.items():
            node = csys.lookup(arc)
            if not node:
                print("!! missing in cappu system:", arc)
                continue
            blob = node.data()
            ti = tarfile.TarInfo(dst)
            ti.mtime = MTIME
            ti.mode = 0o644
            ti.uid = ti.gid = 0
            ti.size = len(blob)
            tout.addfile(ti, io.BytesIO(blob))
            print("add %-44s %8d" % (dst, len(blob)))
            n_out += 1

    print("in %d entries -> out %d entries" % (n_in, n_out))
    print("wrote %s %d bytes" % (OUT, os.path.getsize(OUT)))


if __name__ == "__main__":
    main()
