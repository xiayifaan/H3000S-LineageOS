# -*- coding: utf-8 -*-
"""system22-a.img -> system23-a.img

只改一件事：把取证脚本的执行路径从 /cache/t.sh 换到 /data/local/tmp/t.sh。

原因：TWRP 里 adb（shell 用户）写不进 /cache（root 属主），
但 /data/local/tmp、/sdcard、/tmp 都能 push（已实测）。
而 /data 在 post-fs-data 之前就挂好了，所以 exec 指到 /data/local/tmp 是安全的。

做法（纯字节操作，不依赖「注释块」扫描）：
  1) 找到 22-a 里那条旧的 `on post-fs-data + exec ... /cache/t.sh` 连同它后面的 `#` 填充，
     整段换成同样长度的纯注释行（保持文件大小、保持行结构）。
  2) 在 4271 处那块 114 B 的注释位里写入新 ACTION。
"""
import os, shutil, sys, re
sys.path.insert(0, r"D:\Deepseek\tools")
import androidfs as A

SRC = r"D:\Deepseek\s15\out\system22-a.img"
OUT = r"D:\Deepseek\s15\out\system23-a.img"
USBRC = "/init.usb.rc"

ACTION_OLD = b"on post-fs-data\n    exec - root root -- /system/bin/sh /cache/t.sh\n"
ACTION_NEW = b"on post-fs-data\n    exec - root root -- /system/bin/sh /data/local/tmp/t.sh\n"

if os.path.exists(OUT):
    os.remove(OUT)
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
    assert len(out) == n
    return out


t = open_tree()
ino = t.lookup(USBRC)
d = bytearray(ino.data() or b"")
print("usb.rc size", len(d))

# --- 1) 清掉旧的 /cache 那条 ---
i = bytes(d).find(ACTION_OLD)
if i < 0:
    sys.exit("old action not found")
j = i + len(ACTION_OLD)
while bytes(d[j:j + 2]) == b"#\n":
    j += 2
if bytes(d[j:j + 1]) == b"\n":
    j += 1
span = j - i
d[i:j] = b"#" * (span - 1) + b"\n"
print("cleared old action at %d, span=%d" % (i, span))

# --- 2) 写新 action 到 4271 那块 ---
TARGET_OFF, TARGET_LEN = 4271, 114
seg = bytes(d[TARGET_OFF:TARGET_OFF + TARGET_LEN])
lines = [ln for ln in seg.split(b"\n") if ln.strip()]
if not all(ln.strip().startswith(b"#") for ln in lines):
    print("WARN target segment is not all comment lines:")
    for ln in lines:
        print("   ", ln[:80])
    sys.exit("target block not free")
d[TARGET_OFF:TARGET_OFF + TARGET_LEN] = pad_to(TARGET_LEN, ACTION_NEW)

assert len(d) == len(ino.data())
write_inode(t, ino, bytes(d))

t2 = open_tree()
rc = t2.lookup(USBRC).data()
print("size", len(rc))
print("has tblog        :", b"service tblog" in rc)
print("has old cache    :", b"/cache/t.sh" in rc)
print("has new data tmp :", b"/data/local/tmp/t.sh" in rc)
print("count on post-fs-data:", rc.count(b"\non post-fs-data\n"))
for m in re.finditer(rb"(?m)^on [a-z0-9._-]+", rc):
    print("   ", m.group(0))
print("--- tail of patched region ---")
print(rc[4271:4271 + 114].decode("utf-8", "replace"))
