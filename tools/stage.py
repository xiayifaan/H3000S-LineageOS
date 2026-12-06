import os, sys, tarfile, io, shutil
sys.path.insert(0, r"C:\Users\xiayi_h2\AppData\Local\Temp\dsh_and")
sys.stdout.reconfigure(encoding="utf-8", errors="replace")
import androidfs as A

STOCK = r"D:\deepai\步步高家教机原厂救砖包-a7\system.img"
LOS   = r"D:\deepai\酷安@小六六_小小六的lineageos15.1，基于小米平板3\system.img"
STAGE = r"D:\deepai\out\romstage\system"
PUSH  = os.path.join(os.environ["TEMP"], "dsh_and", "push")
TAROUT= r"D:\deepai\out\restore\cache-mods.tar"
IMG   = r"D:\deepai\out\restore\cache-mods.img"

def open_img(p):
    d = open(p, "rb").read(4)
    dev = A.SparseMap(p) if d == b"\x3a\xff\x26\xed" else A.RawFile(p)
    return A.FsTree(dev)
stock = open_img(STOCK); los = open_img(LOS)

if os.path.exists(r"D:\deepai\out\romstage"): shutil.rmtree(r"D:\deepai\out\romstage")
os.makedirs(STAGE, exist_ok=True); os.makedirs(os.path.dirname(TAROUT), exist_ok=True)

added = []
def put(rel, data, mode=0o644):
    dst = os.path.join(STAGE, rel.replace("/", os.sep))
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    open(dst, "wb").write(data); os.chmod(dst, mode); added.append((rel, len(data)))

def from_img(fs, src, rel, mode=0o644):
    ino = fs.lookup(src)
    if ino is None or not ino.is_reg: print("MISS", src); return False
    put(rel, ino.data(), mode); return True

# 1) graphics libs from stock
for src, rel in [
    ("/vendor/lib64/libdrm.so", "lib64/libdrm.so"),
    ("/lib/libdrm.so", "lib/libdrm.so"),
    ("/vendor/lib64/libgui_ext.so", "vendor/lib64/libgui_ext.so"),
    ("/vendor/lib64/hw/hwcomposer.mt8173.so", "vendor/lib64/hw/hwcomposer.mt8173.so"),
    ("/vendor/lib/hw/hwcomposer.mt8173.so", "vendor/lib/hw/hwcomposer.mt8173.so"),
    ("/vendor/lib64/hw/memtrack.mt8173.so", "vendor/lib64/hw/memtrack.mt8173.so"),
    ("/vendor/lib/hw/memtrack.mt8173.so", "vendor/lib/hw/memtrack.mt8173.so"),
    ("/vendor/lib64/hw/gralloc.mt8173.img.so", "vendor/lib64/hw/gralloc.mt8173.img.so"),
    ("/vendor/lib/hw/gralloc.mt8173.img.so", "vendor/lib/hw/gralloc.mt8173.img.so"),
    ("/vendor/lib64/libgralloc_extra.so", "vendor/lib64/libgralloc_extra.so"),
    ("/vendor/lib/libgralloc_extra.so", "vendor/lib/libgralloc_extra.so"),
    ("/vendor/lib64/libmemtrack_GL.so", "vendor/lib64/libmemtrack_GL.so"),
    ("/vendor/lib/libmemtrack_GL.so", "vendor/lib/libmemtrack_GL.so"),
    ("/lib64/egl/libGLES_android.so", "lib64/egl/libGLES_android.so"),
    ("/lib/egl/libGLES_android.so", "lib/egl/libGLES_android.so"),
]:
    from_img(stock, src, rel)

# 2) firmware from stock /vendor/firmware
FW = ["Shub.bin","WIFI_RAM_CODE_MT6630","WMT.cfg","mt6630_ant_m1.cfg",
      "mt6630_patch_e1_hdr.bin","mt6630_patch_e2_hdr.bin","mt6630_patch_e3_0_hdr.bin",
      "mt6630_patch_e3_1_hdr.bin","rgx.fw.signed"]
for f in FW:
    from_img(stock, "/vendor/firmware/" + f, "vendor/firmware/" + f)

# 3) audio (32-bit MTK HAL + libaudioroute)
for f in ("audio.primary.mt8173.so",):
    p = os.path.join(r"D:\deepai\out\audiofix", f)
    put("vendor/lib/hw/" + f, open(p, "rb").read())
put("lib/libaudioroute.so", open(os.path.join(r"D:\deepai\out\audiofix", "libaudioroute.so"), "rb").read())

# 4) patched platform.xml
src = los.lookup("/etc/permissions/platform.xml").data().decode("utf-8")
anchor = "    <permission name=\"android.permission.READ_EXTERNAL_STORAGE\" />"
anchor2 = "    <permission name=\"android.permission.WRITE_EXTERNAL_STORAGE\" />"
repl = ("    <!-- sdfix:sdcard-gids -->\n"
        "    <permission name=\"android.permission.READ_EXTERNAL_STORAGE\" >\n"
        "        <group gid=\"sdcard_r\" />\n"
        "    </permission>\n"
        "    <permission name=\"android.permission.WRITE_EXTERNAL_STORAGE\" >\n"
        "        <group gid=\"sdcard_r\" />\n"
        "        <group gid=\"sdcard_rw\" />\n"
        "    </permission>")
assert anchor in src and anchor2 in src
src = src.replace(anchor + "\n" + anchor2, repl)
put("etc/permissions/platform.xml", src.encode("utf-8"))

# 5) APKs
def add_apks(dirpath, dest):
    for f in sorted(os.listdir(dirpath)):
        if not f.endswith(".apk"): continue
        name = f[:-4]
        put("%s/%s/%s" % (dest, name, f), open(os.path.join(dirpath, f), "rb").read())
add_apks(r"D:\deepai\out\zhapk",  "priv-app")
add_apks(r"D:\deepai\out\zhapk2", "priv-app")
add_apks(r"D:\deepai\out\zhapk3", "app")
print("entries:", len(added), "bytes:", sum(s for _, s in added))
print("sample:", added[:3])