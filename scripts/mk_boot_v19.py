# -*- coding: utf-8 -*-
"""boot15-v19: 14.1 kernel (AP3220 light sensor) + 15.1 ramdisk + firstboot settings service"""
import sys, gzip, struct
sys.path.insert(0, r"D:\Deepseek\tools")
from mk_installer14 import parse_cpio, emit_cpio

SRC = r"D:\Deepseek\s15\out\boot15-v16.img"
OUT = r"D:\Deepseek\s15\out\boot15-v19.img"

SCRIPT = b"""#!/system/bin/sh
LOG=/data/local/tmp/firstboot.log
exec >>$LOG 2>&1
echo "=== firstboot $(date) ==="
settings put global auto_time 1
settings put global auto_time_zone 1
settings put global ntp_server ntp.aliyun.com
settings put global captive_portal_http_url http://connect.rom.miui.com/generate_204
settings put global captive_portal_https_url http://connect.rom.miui.com/generate_204
settings put global captive_portal_server connect.rom.miui.com
settings put global captive_portal_use_https 0
settings put global captive_portal_mode 1
pm disable-user --user 0 com.android.bluetooth >/dev/null 2>&1
settings put global bluetooth_on 0
settings put system screen_brightness_mode 1
echo done
"""

SVC = b"""
service firstboot /system/bin/sh /sbin/firstboot.sh
    class core
    user root
    group root system
    oneshot
    disabled

on property:sys.boot_completed=1
    start firstboot
"""

d = open(SRC, "rb").read()
ks, ka, rs, ra, ss, sa, tags, page = struct.unpack_from("<8I", d, 8)
koff = page
roff = page + ((ks + page - 1) // page) * page
kernel = d[koff:koff + ks]
rd = d[roff:roff + rs]
raw = gzip.decompress(rd) if rd[:2] == b"\x1f\x8b" else rd
tail_start = roff + ((rs + page - 1) // page) * page
tail = d[tail_start:]

ents = parse_cpio(raw)
print("entries:", len(ents))
# emit_cpio expects devmajor/devminor/rdevmaj/rdevmin
for e in ents:
    dev = e.get("dev", 0)
    rdev = e.get("rdev", 0)
    e["devmajor"] = (dev >> 8) & 0xff
    e["devminor"] = dev & 0xff
    e["rdevmaj"] = (rdev >> 8) & 0xff
    e["rdevmin"] = rdev & 0xff

# add firstboot.sh
ents.append({"name": "sbin/firstboot.sh", "mode": 0o100750, "uid": 0, "gid": 0,
             "nlink": 1, "mtime": 1700000000, "dev": 0, "rdev": 0, "body": SCRIPT,
             "devmajor": 0, "devminor": 0, "rdevmaj": 0, "rdevmin": 0})

# patch init.rc
for e in ents:
    if e["name"] == "init.rc":
        txt = e["body"]
        if b"sys.boot_completed=1\n    start firstboot" in txt:
            print("WARN: already patched")
        txt = txt + SVC
        e["body"] = txt
        print("init.rc patched, new size:", len(txt))
        break
else:
    sys.exit("init.rc not found")

newraw = emit_cpio(ents, 1000)
newrd = gzip.compress(newraw, 9)
print("cpio raw:", len(newraw), "-> gzip:", len(newrd), "(old ramdisk", len(rd), ")")

hdr = bytearray(d[:page])
struct.pack_into("<8I", hdr, 8, ks, ka, len(newrd), ra, ss, sa, tags, page)

def pad(b):
    return b + b"\x00" * ((page - len(b) % page) % page)

out = bytes(hdr) + pad(kernel) + pad(newrd) + tail
open(OUT, "wb").write(out)
print("wrote", OUT, len(out), "bytes")
print("kpd check: firstboot in init.rc ->", b"start firstboot" in newraw, "| script ->", b"ntp.aliyun.com" in newraw)
