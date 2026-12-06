# -*- coding: utf-8 -*-
"""MTK / BBK logo.bin 工具（本机实测格式）

结构（H3000S 原厂 logo.bin，1,174,560 字节）:
  0x000  u32 magic1 = 0x58881688
  0x004  u32 size   = 文件长度 - 1
  0x008  char name[16] = "logo"
  0x030  u32 magic2 = 0x58891689
  0x034  u32 0x200 (512)
  0x038  u32 1
  0x044  u32 16
  0x230  u32 offsets[...]  递增偏移表（相对 0x230）
  0x2E4  zlib 流  ->  W*H*4 字节 BGRA

用法:
  python mtklogo.py list    logo.bin
  python mtklogo.py extract logo.bin out.png [W H]
  python mtklogo.py replace logo.bin in.png out.bin [W H]
"""
import sys, struct, zlib

M1 = 0x58881688
M2 = 0x58891689
IMG_HDR = 0x30          # second-level header offset
TBL_OFF = 0x230         # offset table
DATA_OFF = 0x2E4        # zlib stream

def load(path):
    d = open(path, "rb").read()
    if struct.unpack_from("<I", d, 0)[0] != M1:
        raise SystemExit("not a logo.bin (magic1 mismatch)")
    if struct.unpack_from("<I", d, IMG_HDR)[0] != M2:
        raise SystemExit("magic2 mismatch at 0x30")
    raw = zlib.decompress(d[DATA_OFF:])
    return d, raw

def guess_wh(n):
    # 32bpp; 本机 1536x2048
    for w, h in ((1536, 2048), (2048, 1536), (1024, 768), (1920, 1200)):
        if w * h * 4 == n:
            return w, h
    return None, None

def cmd_list(path):
    d, raw = load(path)
    size = struct.unpack_from("<I", d, 4)[0]
    name = d[8:24].split(b"\x00")[0].decode("latin1")
    # 偏移表长度：递增到不再递增
    vals, prev, n = [], -1, 0
    while n < 400:
        v = struct.unpack_from("<I", d, TBL_OFF + n * 4)[0]
        if v <= prev or v > len(d):
            break
        vals.append(v); prev = v; n += 1
    w, h = guess_wh(len(raw))
    print("file        : %s (%d bytes)" % (path, len(d)))
    print("magic1      : 0x%08x   declared size: %d" % (M1, size))
    print("name        : %r" % name)
    print("offset table: %d entries @0x%x, first=0x%x last=0x%x"
          % (len(vals), TBL_OFF, vals[0] if vals else 0, vals[-1] if vals else 0))
    print("zlib @0x%x : %d bytes -> %d bytes (%dx%d BGRA)"
          % (DATA_OFF, len(d) - DATA_OFF, len(raw), w or 0, h or 0))
    return d, raw, w, h

def cmd_extract(path, out, w=None, h=None):
    d, raw, gw, gh = cmd_list(path)
    w = int(w) if w else gw
    h = int(h) if h else gh
    if not w or len(raw) != w * h * 4:
        raise SystemExit("size mismatch: raw=%d, %dx%d*4=%d" % (len(raw), w, h, w * h * 4))
    from PIL import Image
    img = Image.frombytes("RGBA", (w, h), raw)
    b, g, r, a = img.split()
    Image.merge("RGBA", (r, g, b, a)).convert("RGB").save(out)
    print("wrote", out)

def cmd_replace(path, imgpath, out, w=None, h=None):
    d, raw = load(path)
    gw, gh = guess_wh(len(raw))
    w = int(w) if w else gw
    h = int(h) if h else gh
    from PIL import Image
    img = Image.open(imgpath).convert("RGB")
    if img.size != (w, h):
        img = img.resize((w, h))
        print("resized to %dx%d" % (w, h))
    r, g, b = img.split()
    bgra = Image.merge("RGBA", (r, g, b, Image.new("L", (w, h), 255)))
    # 转回 BGRA 字节序
    rr, gg, bb, aa = bgra.split()
    data = Image.merge("RGBA", (bb, gg, rr, aa)).tobytes()
    comp = zlib.compress(data, 9)
    room = len(d) - DATA_OFF
    if len(comp) > room:
        print("ERROR: compressed %d > original room %d，放不下" % (len(comp), room))
        raise SystemExit(2)
    head = bytearray(d[:DATA_OFF])          # 保留原头（含偏移表）
    comp = comp + b"\x00" * (room - len(comp))   # 原地填充到原长度
    with open(out, "wb") as f:
        f.write(head)
        f.write(comp)
    print("wrote %s (%d bytes, 与原件等长)" % (out, len(head) + len(comp)))

if __name__ == "__main__":
    a = sys.argv[1:]
    if not a:
        print(__doc__); raise SystemExit(1)
    c = a[0]
    if c == "list" and len(a) >= 2:
        cmd_list(a[1])
    elif c == "extract" and len(a) >= 3:
        cmd_extract(*a[1:])
    elif c == "replace" and len(a) >= 4:
        cmd_replace(*a[1:])
    else:
        print(__doc__); raise SystemExit(1)
