#!/usr/bin/env python3
"""Apply the 15.1 fixes into system.img in place (xattrs preserved)."""
import io
import os
import sys
import tarfile

sys.path.insert(0, r"D:\Deepseek\s15")
from ext4patch import Ext4

BASE = r"D:\Deepseek\酷安@小六六_小小六的lineageos15.1，基于小米平板3\system.img"
OUT = r"D:\Deepseek\s15\out\system15-fix1.img"
MODS = r"D:\Deepseek\out\restore\cache-mods.img"
STOCK = r"D:\Deepseek\步步高家教机原厂救砖包-a7\system.img"
CAPPU = r"D:\Deepseek\work\cappu-system.img"

def main():
    if not os.path.exists(OUT):
        print("copying base ->", OUT)
        with open(BASE, "rb") as src, open(OUT, "wb") as dst:
            while True:
                b = src.read(1 << 22)
                if not b:
                    break
                dst.write(b)

    fs = Ext4(OUT)
    print("base blocks=%d free=%d" % (fs.blocks, fs.sb and __import__("struct").unpack_from("<I", fs.sb, 12)[0]))

    # 1) the previous window's 67 mods (Chinese APKs, platform.xml, graphics, firmware)
    print("[1] mods tar")
    tf = tarfile.open(MODS, "r")
    n_add = n_rep = 0
    for m in tf.getmembers():
        if not m.isfile():
            continue
        data = tf.extractfile(m).read()
        path = m.name
        if fs.lookup(path):
            fs.replace(path, data, verbose=False)
            n_rep += 1
        else:
            fs.add(path, data, verbose=False)
            n_add += 1
    print("    replaced=%d added=%d" % (n_rep, n_add))

    # 2) bluetooth: 32-bit vendor lib in the 32-bit path, and stop the broken 64-bit HAL
    print("[2] bluetooth")
    lib = fs.read_file(fs.lookup("vendor/lib64/libbt-vendor.so"))
    if fs.lookup("vendor/lib/libbt-vendor.so"):
        fs.replace("vendor/lib/libbt-vendor.so", lib, verbose=False)
        print("    vendor/lib/libbt-vendor.so replaced %d" % len(lib))
    else:
        fs.add("vendor/lib/libbt-vendor.so", lib)
    rc = "vendor/etc/init/android.hardware.bluetooth@1.0-service.rc"
    if fs.lookup(rc):
        fs.rename(rc, "android.hardware.bluetooth@1.0-service.rc.off")

    # 3) build.prop
    print("[3] build.prop")
    ino = fs.lookup("build.prop")
    txt = fs.read_file(ino).decode("utf-8", "replace")
    def setp(t, k, v):
        lines = t.split("\n")
        out = []
        hit = False
        for ln in lines:
            if ln.startswith(k + "="):
                out.append(k + "=" + v)
                hit = True
            else:
                out.append(ln)
        if not hit:
            out.append(k + "=" + v)
        return "\n".join(out)
    for k, v in [("persist.sys.aal.function", "0"),
                 ("ro.btconfig.if", "stp"),
                 ("ro.btconfig.dev", "/dev/stpbt"),
                 ("ro.btconfig.vendor", "mtk"),
                 ("ro.btconfig.chip", "MT6630"),
                 ("wifi.interface", "wlan0")]:
        txt = setp(txt, k, v)
    fs.replace("build.prop", txt.encode("utf-8"))
    print("    build.prop %d bytes" % len(txt))

    # 4) apps removed from the port
    print("[4] Snap / Recorder")
    cf = Ext4(CAPPU)
    for pkg, apk in [("Snap", "priv-app/Snap/Snap.apk"), ("Recorder", "priv-app/Recorder/Recorder.apk")]:
        src = "/" + apk
        if not cf.lookup(src):
            print("    MISSING in cappu:", src)
            continue
        data = cf.read_file(cf.lookup(src))
        d = "priv-app/" + pkg
        if not fs.lookup(d):
            fs.mkdir(d)
        if fs.lookup(apk):
            fs.replace(apk, data, verbose=False)
        else:
            fs.add(apk, data)
        print("    %-40s %d" % (apk, len(data)))
    cf.close()

    fs.close()
    print("done ->", OUT, os.path.getsize(OUT))

if __name__ == "__main__":
    main()
