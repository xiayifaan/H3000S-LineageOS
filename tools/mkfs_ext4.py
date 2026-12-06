import os, sys, struct, time, uuid

SRC = r"D:\deepai\work\p14\system"
LINKS = r"D:\deepai\out\p14\links.sh"
OUT = r"D:\deepai\out\p14\system14.img"
BS = 4096
TOTAL_BLOCKS = 655360
BLOCKS_PER_GROUP = 32768
INODES_PER_GROUP = 8192
INODE_SIZE = 256
NGROUPS = TOTAL_BLOCKS // BLOCKS_PER_GROUP
ITABLE_BLOCKS = INODES_PER_GROUP * INODE_SIZE // BS
TOTAL_INODES = NGROUPS * INODES_PER_GROUP
MAX_EXT = 32768

used_blocks = set()
used_inodes = set()
def b2o(b): return b * BS

entries = []
by_rel = {}
def scan(path, parent, rel):
    st = os.stat(path)
    isdir = os.path.isdir(path)
    node = dict(path=path, parent=parent, rel=rel, isdir=isdir, islink=False,
                mode=st.st_mode, size=0 if isdir else st.st_size, target=None, children=[])
    idx = len(entries); entries.append(node); by_rel[rel] = idx
    if isdir:
        for name in sorted(os.listdir(path)):
            p = os.path.join(path, name)
            if os.path.islink(p):
                continue
            node["children"].append(scan(p, idx, (rel + "/" + name) if rel else name))
    return idx
scan(SRC, -1, "")

nlinks = 0
if os.path.exists(LINKS):
    for line in open(LINKS, encoding="utf-8"):
        line = line.strip()
        if not line.startswith("ln -sf "):
            continue
        parts = line.split()
        if len(parts) < 4:
            continue
        target = parts[2]
        path = parts[3].replace("/system/", "", 1)
        if not path or path in by_rel:
            continue
        parent_rel = os.path.dirname(path)
        if parent_rel not in by_rel:
            continue
        idx = len(entries)
        entries.append(dict(path=None, parent=by_rel[parent_rel], rel=path, isdir=False,
                            islink=True, mode=0o120777, size=len(target), target=target, children=[]))
        by_rel[path] = idx
        entries[by_rel[parent_rel]]["children"].append(idx)
        nlinks += 1
print("nodes:", len(entries), "symlinks:", nlinks)

gd_blocks = max(1, (NGROUPS * 32 + BS - 1) // BS)
group_meta = []
for g in range(NGROUPS):
    base = g * BLOCKS_PER_GROUP
    bb = base + 1 + gd_blocks
    ib = bb + 1
    it = ib + 1
    group_meta.append(dict(bb=bb, ib=ib, it=it))
    for b in range(base, it + ITABLE_BLOCKS):
        used_blocks.add(b)

next_ino = 11
ino_of = {}
for idx in range(len(entries)):
    if idx == 0:
        ino_of[idx] = 2
    else:
        ino_of[idx] = next_ino; next_ino += 1
print("inodes:", next_ino)

alloc_ptr = 0
def alloc_run(maxlen):
    global alloc_ptr
    while True:
        while alloc_ptr < TOTAL_BLOCKS and alloc_ptr in used_blocks:
            alloc_ptr += 1
        if alloc_ptr >= TOTAL_BLOCKS:
            raise RuntimeError("out of space")
        run = 0
        while run < maxlen and (alloc_ptr + run) not in used_blocks:
            run += 1
        if run == 0:
            alloc_ptr += 1
            continue
        start = alloc_ptr
        for b in range(start, start + run):
            used_blocks.add(b)
        alloc_ptr = start + run
        return start, run

def alloc_extents(nblocks):
    ex = []
    left = nblocks
    while left > 0:
        start, run = alloc_run(min(left, MAX_EXT))
        ex.append((start, run)); left -= run
    return ex

for e in entries:
    if e["isdir"] or e["islink"]:
        e["extents"] = []; e["blocks"] = 0
        continue
    n = (e["size"] + BS - 1) // BS
    e["extents"] = alloc_extents(n) if n else []
    e["blocks"] = n

def ftype(e):
    if e["isdir"]:
        return 2
    if e["islink"]:
        return 7
    return 1

for idx, e in enumerate(entries):
    if not e["isdir"]:
        continue
    items = [(ino_of[idx], ".", 2), (ino_of[e["parent"]] if e["parent"] >= 0 else 2, "..", 2)]
    for c in e["children"]:
        items.append((ino_of[c], os.path.basename(entries[c]["rel"]), ftype(entries[c])))
    groups, cur, cur_len = [], [], 0
    for it in items:
        need = (8 + len(it[1].encode()) + 3) & ~3
        if cur and cur_len + need > BS:
            groups.append(cur); cur, cur_len = [], 0
        cur.append(it); cur_len += need
    groups.append(cur)
    blks = []
    for group in groups:
        buf = bytearray(BS); off = 0; last_off = 0
        for (ino, name, ft) in group:
            nb = name.encode(); l = (8 + len(nb) + 3) & ~3
            last_off = off
            struct.pack_into("<IHBB", buf, off, ino, l, len(nb), ft)
            buf[off + 8:off + 8 + len(nb)] = nb
            off += l
        struct.pack_into("<H", buf, last_off + 4, BS - last_off)
        blks.append(bytes(buf))
    ex = alloc_extents(len(blks))
    e["extents"] = ex
    e["dirblk"] = []
    bi = 0
    for (start, run) in ex:
        for k in range(run):
            e["dirblk"].append((start + k, blks[bi])); bi += 1
    e["size"] = len(blks) * BS
    e["blocks"] = len(blks)

def iblock_of(extents):
    ib = bytearray(60)
    struct.pack_into("<HHHH", ib, 0, 0xF30A, len(extents), 4, 0)
    lblk = 0; off = 12
    for (start, ln) in extents:
        struct.pack_into("<IHHI", ib, off, lblk, ln, start >> 32, start & 0xFFFFFFFF)
        off += 12; lblk += ln
    return bytes(ib)

subdir_count = {idx: 0 for idx in range(len(entries))}
for idx, e in enumerate(entries):
    if e["parent"] >= 0 and e["isdir"]:
        subdir_count[e["parent"]] += 1

now = int(time.time())
inode_table = {}
for idx, e in enumerate(entries):
    ino = ino_of[idx]
    if e["islink"]:
        mode = 0o120777
    else:
        mode = (0o040000 if e["isdir"] else 0o100000) | (e["mode"] & 0o7777)
    i = bytearray(INODE_SIZE)
    struct.pack_into("<H", i, 0, mode)
    struct.pack_into("<I", i, 4, e["size"] & 0xFFFFFFFF)
    struct.pack_into("<I", i, 8, now)
    struct.pack_into("<I", i, 12, now)
    struct.pack_into("<I", i, 16, now)
    links = (2 + subdir_count[idx]) if e["isdir"] else 1
    struct.pack_into("<H", i, 26, links)
    struct.pack_into("<I", i, 28, (e["blocks"] * BS) // 512)
    if e["islink"]:
        tb = e["target"].encode()
        i[40:40 + len(tb)] = tb
    elif e["isdir"] or e["extents"]:
        if len(e["extents"]) > 4:
            raise RuntimeError("too many extents: %s %d" % (e["rel"], len(e["extents"])))
        struct.pack_into("<I", i, 32, 0x80000)
        i[40:100] = iblock_of(e["extents"])
    struct.pack_into("<I", i, 108, (e["size"] >> 32) & 0xFFFFFFFF)
    inode_table[ino] = bytes(i)
    used_inodes.add(ino)

f = open(OUT, "wb"); f.truncate(TOTAL_BLOCKS * BS)
sb = bytearray(BS)
struct.pack_into("<I", sb, 0x00, TOTAL_INODES)
struct.pack_into("<I", sb, 0x04, TOTAL_BLOCKS)
struct.pack_into("<I", sb, 0x0C, TOTAL_BLOCKS - len(used_blocks))
struct.pack_into("<I", sb, 0x10, TOTAL_INODES - len(used_inodes))
struct.pack_into("<I", sb, 0x14, 0)
struct.pack_into("<I", sb, 0x18, 2)
struct.pack_into("<I", sb, 0x1C, 2)
struct.pack_into("<I", sb, 0x20, BLOCKS_PER_GROUP)
struct.pack_into("<I", sb, 0x24, BLOCKS_PER_GROUP)
struct.pack_into("<I", sb, 0x28, INODES_PER_GROUP)
struct.pack_into("<I", sb, 0x2C, now)
struct.pack_into("<I", sb, 0x30, now)
struct.pack_into("<h", sb, 0x36, -1)
struct.pack_into("<H", sb, 0x38, 0xEF53)
struct.pack_into("<H", sb, 0x3A, 1)
struct.pack_into("<H", sb, 0x3C, 1)
struct.pack_into("<I", sb, 0x40, now)
struct.pack_into("<I", sb, 0x4C, 1)
struct.pack_into("<I", sb, 0x54, 11)
struct.pack_into("<H", sb, 0x58, INODE_SIZE)
struct.pack_into("<I", sb, 0x60, 0x42)
struct.pack_into("<I", sb, 0x64, 0x2)
sb[0x68:0x78] = uuid.UUID("da594c53-9beb-f85c-85c5-cedf76546f7a").bytes
sb[0x78:0x88] = b"system".ljust(16, b"\0")
f.seek(1024); f.write(sb)
for g in range(1, NGROUPS):
    f.seek(b2o(g * BLOCKS_PER_GROUP)); f.write(sb)

gdt = bytearray(gd_blocks * BS)
for g in range(NGROUPS):
    base = g * BLOCKS_PER_GROUP; gm = group_meta[g]; off = g * 32
    used_in_grp = sum(1 for b in used_blocks if base <= b < base + BLOCKS_PER_GROUP)
    gfree = BLOCKS_PER_GROUP - used_in_grp
    ifree = INODES_PER_GROUP - sum(1 for k in range(INODES_PER_GROUP)
                                   if (g * INODES_PER_GROUP + k + 1) in used_inodes)
    useddirs = sum(1 for k in range(INODES_PER_GROUP)
                   if (g * INODES_PER_GROUP + k + 1) in inode_table and
                   (inode_table[g * INODES_PER_GROUP + k + 1][0] & 0xF0) == 0x40)
    struct.pack_into("<III", gdt, off, gm["bb"], gm["ib"], gm["it"])
    struct.pack_into("<HHH", gdt, off + 12, gfree, ifree, useddirs)
for g in range(NGROUPS):
    f.seek(b2o(g * BLOCKS_PER_GROUP + 1)); f.write(gdt)

for g in range(NGROUPS):
    base = g * BLOCKS_PER_GROUP; gm = group_meta[g]
    bm = bytearray(BS)
    for b in range(base, base + BLOCKS_PER_GROUP):
        if b in used_blocks:
            k = b - base; bm[k >> 3] |= (1 << (k & 7))
    ibm = bytearray(BS)
    for k in range(INODES_PER_GROUP):
        if (g * INODES_PER_GROUP + k + 1) in used_inodes:
            ibm[k >> 3] |= (1 << (k & 7))
    tbl = bytearray(ITABLE_BLOCKS * BS)
    for k in range(INODES_PER_GROUP):
        ino = g * INODES_PER_GROUP + k + 1
        if ino in inode_table:
            tbl[k * INODE_SIZE:(k + 1) * INODE_SIZE] = inode_table[ino]
    f.seek(b2o(gm["bb"])); f.write(bm)
    f.seek(b2o(gm["ib"])); f.write(ibm)
    f.seek(b2o(gm["it"])); f.write(tbl)

for e in entries:
    if e["isdir"]:
        for (blk, data) in e.get("dirblk", []):
            f.seek(b2o(blk)); f.write(data)

bsz = 8 << 20
for e in entries:
    if e["isdir"] or e["islink"] or not e["extents"]:
        continue
    with open(e["path"], "rb") as src:
        for (start, run) in e["extents"]:
            left = run * BS
            f.seek(b2o(start))
            while left > 0:
                chunk = src.read(min(bsz, left))
                if not chunk:
                    break
                f.write(chunk); left -= len(chunk)
f.close()
print("OK", OUT, os.path.getsize(OUT), "used_blocks", len(used_blocks))
