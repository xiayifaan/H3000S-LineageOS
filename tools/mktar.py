import os, sys, io, zlib, tarfile, struct, hashlib, shutil
sys.stdout.reconfigure(encoding="utf-8", errors="replace")
STAGE = r"D:\deepai\out\romstage\system"
REST  = r"D:\deepai\out\restore"
os.makedirs(REST, exist_ok=True)
TAR  = os.path.join(REST, "cache-mods.tar")
CIMG = os.path.join(REST, "cache-mods.img")

# --- build tar (uncompressed, deterministic) ---
entries = []
for root, dirs, files in os.walk(STAGE):
    dirs.sort()
    for f in sorted(files):
        full = os.path.join(root, f)
        rel = os.path.relpath(full, STAGE).replace(os.sep, "/")
        entries.append((rel, full))
entries.sort()
with tarfile.open(TAR, "w", format=tarfile.GNU_FORMAT) as tf:
    for rel, full in entries:
        ti = tf.gettarinfo(full, arcname=rel)
        ti.uid = 0; ti.gid = 0; ti.uname = "root"; ti.gname = "root"
        ti.mtime = 1700000000
        with open(full, "rb") as fh:
            tf.addfile(ti, fh)
tsize = os.path.getsize(TAR)
blocks = (tsize + 4095) // 4096
with open(TAR, "rb") as fh:
    data = fh.read()
pad = blocks * 4096 - len(data)
with open(CIMG, "wb") as fh:
    fh.write(data); fh.write(b"\0" * pad)
print("tar=%d blocks=%d img=%d entries=%d" % (tsize, blocks, os.path.getsize(CIMG), len(entries)))
print("sha tar", hashlib.sha256(data).hexdigest()[:16], "img", hashlib.sha256(open(CIMG,"rb").read()).hexdigest()[:16])
open(os.path.join(REST, "mods.blocks"), "w").write(str(blocks))