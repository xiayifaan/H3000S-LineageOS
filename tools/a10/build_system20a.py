# -*- coding: utf-8 -*-
"""cappu17/system.img -> system20-a.img

思路：不动 ramdisk、不动 /data 的挂载结构，直接把「nvram_daemon 去哪里找
fstab」这个字符串改掉。

  libnvram.so 里是：  /data/nvram/fstab.%s   (20 字节)
  改成：              /vendor/etc/fstab.%s   (20 字节，等长)

这样 nvram_daemon / 音频 HAL 都会直接读我们放在 /vendor/etc/fstab.mt8173
的那份（已经换成我们的 mtk-msdc 路径），不需要 /nvdata 目录、也不需要
把 nvdata 分区挂到 /data 下面（上一版就是这么干，结果 3 秒重启）。

改动：
  1) /system/vendor/etc/fstab.mt8173  —— 平台路径换成我们的；去掉 /cust /persist（总长仍 3,969）
  2) /system/vendor/lib/libnvram.so   —— 字符串等长替换
  3) /system/vendor/lib64/libnvram.so —— 同上
  4) /init.usb.rc                     —— 第一段 >=100B 注释换成 service tblog（class core）
"""
import os, shutil, sys
sys.path.insert(0, r"D:\Deepseek\tools")
import androidfs as A

SRC = r"D:\Deepseek\work\cappu17\system.img"
OUT = r"D:\Deepseek\s15\out\system20-a.img"

FSTAB = "/system/vendor/etc/fstab.mt8173"
LIBS = ["/system/vendor/lib/libnvram.so", "/system/vendor/lib64/libnvram.so"]
USBRC = "/init.usb.rc"

THEIRPREFIX = b"/dev/block/platform/soc/11230000.mmc/by-name/"
OURPREFIX = b"/dev/block/platform/mtk-msdc.0/11230000.MSDC0/by-name/"

NEEDLE = b"/data/nvram/fstab.%s"
REPL = b"/vendor/etc/fstab.%s"
assert len(NEEDLE) == len(REPL) == 20

if not os.path.exists(OUT) or os.path.getsize(OUT) != os.path.getsize(SRC):
    print("copy ->", OUT)
    shutil.copyfile(SRC, OUT)


def open_tree():
    return A.FsTree(A.RawFile(OUT))


def write_inode(t, ino, data):
    ext4 = t.fs
    bs = ext4.bs
    fd = open(OUT, "r+b")
    for lb, pb, cnt in ext4.iter_blocks(ino):
        b_start, b_end = lb * bs, (lb + cnt) * bs
        if b_end <= 0 or b_start >= len(data):
            continue
        s, e = max(b_start, 0), min(b_end, len(data))
        fd.seek(pb * bs + (s - b_start))
        fd.write(data[s:e])
    fd.flush(); os.fsync(fd.fileno()); fd.close()


def find_comment_block(data, min_len):
    lines = data.split(b"\n")
    pos = 0
    start, blk = None, []
    for ln in lines:
        st = ln.strip()
        if st.startswith(b"#") and st != b"#":
            if not blk:
                start = pos
            blk.append(ln)
        else:
            if blk:
                payload = b"\n".join(blk) + b"\n"
                if len(payload) >= min_len:
                    return start, payload
                blk = []
        pos += len(ln) + 1
    return None, None


def pad_to(n, head):
    need = n - len(head)
    assert need >= 0, (len(head), n)
    pad = b""
    while len(pad) + 2 <= need:
        pad += b"#\n"
    rem = need - len(pad)
    if rem == 1:
        pad += b"\n"
    elif rem == 2:
        pad += b"#\n"
    out = head + pad
    assert len(out) == n, (len(out), n)
    return out


# 1) fstab
t = open_tree()
ino = t.lookup(FSTAB)
old = ino.data() or b""
lines = old.split(b"\n")
keep = []
for ln in lines:
    if b" /cust " in ln or b"/cust " in ln or b" /persist " in ln or ln.rstrip().endswith(b"/persist"):
        print("drop:", ln.decode("utf-8", "replace")[:60])
        continue
    keep.append(ln.replace(THEIRPREFIX, OURPREFIX))
new = b"\n".join(keep)
if not new.endswith(b"\n"):
    new += b"\n"
if len(new) > len(old):
    sys.exit("fstab grew")
body = b"\n# ---- padding ----\n"
while len(new) + len(body) < len(old):
    body += b"# " + b"." * 60 + b"\n"
new += body[: len(old) - len(new)]
assert len(new) == len(old)
write_inode(t, ino, new)
print("fstab", len(new), "OK")

# 2) libnvram.so x2
for lib in LIBS:
    t = open_tree()
    ino = t.lookup(lib)
    if ino is None:
        print("MISS", lib); continue
    d = ino.data() or b""
    c = d.count(NEEDLE)
    print(lib, len(d), "needle count", c)
    if c != 1:
        print("  !!! unexpected count, skip"); continue
    d2 = d.replace(NEEDLE, REPL)
    assert len(d2) == len(d)
    write_inode(t, ino, d2)

# 3) init.usb.rc : tblog service
t = open_tree()
ino = t.lookup(USBRC)
d = ino.data() or b""
start, blk = find_comment_block(d, 100)
if blk is None:
    sys.exit("no comment block")
svc = (b"service tblog /system/bin/sh /cache/tblog.sh\n"
       b"    class core\n"
       b"    user root\n"
       b"    oneshot\n")
d2 = d[:start] + pad_to(len(blk), svc) + d[start + len(blk):]
assert len(d2) == len(d)
write_inode(t, ino, d2)
print("usb.rc", len(d2), "OK  tblog at", start, "block", len(blk))

# verify
t2 = open_tree()
fs2 = t2.lookup(FSTAB).data()
print("fstab", len(fs2), "has OURPREFIX:", OURPREFIX in fs2, "/cust gone:", b"/cust" not in fs2)
for lib in LIBS:
    d = t2.lookup(lib).data()
    print(lib, "-> /vendor:", d.count(REPL), "| old:", d.count(NEEDLE))
rc = t2.lookup(USBRC).data()
print("usbrc tblog:", b"service tblog" in rc, "| size", len(rc))
