#!/usr/bin/env python3
"""Build out/flash15/system15-v1-cappu.img (ext4) from system15-v1-cappu.tar.

Same builder as mk_system14_img.py; only TAR/OUT/size differ. The 15.1 payload
(system + vendor merged) needs ~1236 MiB, so 1536 MiB still leaves ~250 MiB free.

Why we build the image ourselves
--------------------------------
* the Windows port of mke2fs cannot populate a tree: `-d <dir>` dies with
  "Illegal byte sequence while lstat" and `-d <tar>` needs libarchive, which is
  not compiled in;
* there is no Linux / WSL / e2fsprogs on this machine;
* the fastboot route the user wants only needs ONE file: a system image that is
  already correct (modes, owners, symlinks), so the tablet never has to run an
  installer.

Layout (deliberately the simplest ext4 the 3.18 kernel can mount):
    block size 4096, 655360 blocks (2560 MiB), no journal, no flex_bg,
    no metadata_csum, no 64bit, no dir_index, features = FILETYPE | EXTENTS,
    read-only compat = LARGE_FILE, inode size 256, 8192 inodes/group (20 groups).

Populated from the tar, so every inode gets the mode / uid / gid / symlink the
cappu updater-script prescribes.
"""
import hashlib
import os
import struct
import sys
import tarfile
import time
import uuid

BS = 4096
# The partition is 5120 MiB but the filesystem does not have to fill it.  It is
# kept at 1536 MiB because the Windows platform-tools fastboot.exe is a 32-bit
# binary: a 2560 MiB raw image makes it die with std::bad_alloc before it sends
# a single byte, while 1536 MiB maps fine.  Only ~905 MiB is actually used.
TOTAL_BLOCKS = 393216          # 1536 MiB
BPG = 32768                    # blocks per group
NGROUPS = TOTAL_BLOCKS // BPG   # 12
IPG = 8192                     # inodes per group
ISZ = 256                      # inode size
ITBL = IPG * ISZ // BS         # 512 blocks of inode table per group
GD_BLOCKS = (NGROUPS * 32 + BS - 1) // BS   # 1

FEATURE_INCOMPAT = 0x2 | 0x40            # FILETYPE | EXTENTS
FEATURE_RO_COMPAT = 0x1 | 0x2            # SPARSE_SUPER(unused) | LARGE_FILE
FEATURE_COMPAT = 0x0

TAR = r"D:\Deepseek\out\flash15\system15.tar"
OUT = r"D:\Deepseek\out\flash15\system15.img"
MTIME = 1700000000
UUID = uuid.UUID("da594c53-9beb-f85c-85c5-cedf76546f7a")

EXTENTS_FL = 0x80000


# --------------------------------------------------------------------------- #
# tree
# --------------------------------------------------------------------------- #
class Node:
    __slots__ = ("path", "name", "kind", "mode", "uid", "gid", "size", "target",
                 "member", "ino", "parent", "children", "runs", "nblocks")

    def __init__(self, path, kind, mode, uid, gid, size=0, target=None, member=None):
        self.path = path
        self.name = path.rsplit("/", 1)[-1]
        self.kind = kind          # 'dir' | 'file' | 'link'
        self.mode = mode
        self.uid = uid
        self.gid = gid
        self.size = size
        self.target = target
        self.member = member
        self.ino = 0
        self.parent = None
        self.children = []
        self.runs = []
        self.nblocks = 0


def load_tar(path):
    nodes = {}
    root = Node("", "dir", 0o755, 0, 0)
    nodes[""] = root
    with tarfile.open(path) as tf:
        for m in tf:
            name = m.name
            while name.startswith("./"):
                name = name[2:]
            name = name.strip("/")
            if not name:
                continue
            if m.isdir():
                nodes[name] = Node(name, "dir", m.mode & 0o7777, m.uid, m.gid)
            elif m.issym():
                tgt = m.linkname
                nodes[name] = Node(name, "link", 0o777, m.uid, m.gid,
                                   size=len(tgt.encode()), target=tgt)
            elif m.isreg():
                nodes[name] = Node(name, "file", m.mode & 0o7777, m.uid, m.gid,
                                   size=m.size, member=m)
            else:
                raise SystemExit("unsupported tar member: %s" % name)
    # parent dirs must exist (tar ships all 195 of them)
    for name in list(nodes):
        if not name:
            continue
        parent = name.rsplit("/", 1)[0] if "/" in name else ""
        if parent not in nodes:
            raise SystemExit("missing parent dir in tar: %r for %r" % (parent, name))
        nodes[name].parent = parent
        nodes[parent].children.append(name)
    for n in nodes.values():
        n.children.sort()
    return nodes


# --------------------------------------------------------------------------- #
# block allocator: sequential, contiguous runs inside one group
# --------------------------------------------------------------------------- #
class Alloc:
    def __init__(self, data_start, data_end):
        self.data_start = data_start      # list per group
        self.data_end = data_end
        self.g = 0
        self.cur = data_start[0]
        self.used = bytearray(TOTAL_BLOCKS)   # 1 = allocated

    def _mark(self, start, n):
        for b in range(start, start + n):
            self.used[b] = 1

    def alloc(self, n, max_runs=4):
        for _ in range(NGROUPS + 1):
            runs = []
            g, cur = self.g, self.cur
            left = n
            ok = True
            while left > 0:
                if g >= NGROUPS:
                    raise SystemExit("out of space")
                if cur >= self.data_end[g]:
                    g += 1
                    cur = self.data_start[g] if g < NGROUPS else 0
                    continue
                take = min(left, self.data_end[g] - cur)
                if len(runs) == max_runs:
                    ok = False
                    break
                runs.append((cur, take))
                cur += take
                left -= take
            if ok:
                self.g, self.cur = g, cur
                for s, l in runs:
                    self._mark(s, l)
                return runs
            # too fragmented: restart at the beginning of the next group
            self.g += 1
            if self.g >= NGROUPS:
                raise SystemExit("no room for a %d-block file" % n)
            self.cur = self.data_start[self.g]
        raise SystemExit("allocation failed for %d blocks" % n)


# --------------------------------------------------------------------------- #
# inode / extent / dir encoding
# --------------------------------------------------------------------------- #
def extent_block(runs):
    """i_block[60]: extent tree header with depth 0 (<=4 extents)."""
    assert len(runs) <= 4, runs
    hdr = struct.pack("<HHHHI", 0xF30A, len(runs), 4, 0, 0)
    body = b"".join(struct.pack("<IHHI", lblk, ln, (start >> 32) & 0xFFFF,
                                start & 0xFFFFFFFF)
                    for lblk, (start, ln) in accumulate_runs(runs))
    return hdr + body + b"\x00" * (60 - len(hdr) - len(body))


def accumulate_runs(runs):
    lblk = 0
    for start, ln in runs:
        yield lblk, (start, ln)
        lblk += ln


def build_inode(n, link_count, subdirs=0):
    i = bytearray(ISZ)
    if n.kind == "dir":
        mode = 0o40000 | n.mode
    elif n.kind == "link":
        mode = 0o120000 | 0o777
    else:
        mode = 0o100000 | n.mode
    struct.pack_into("<H", i, 0, mode)
    struct.pack_into("<H", i, 2, n.uid & 0xFFFF)
    struct.pack_into("<I", i, 4, n.size & 0xFFFFFFFF)
    struct.pack_into("<I", i, 8, MTIME)
    struct.pack_into("<I", i, 12, MTIME)
    struct.pack_into("<I", i, 16, MTIME)
    struct.pack_into("<H", i, 24, n.gid & 0xFFFF)
    struct.pack_into("<H", i, 26, link_count)
    struct.pack_into("<I", i, 28, n.nblocks * (BS // 512))
    fast_link = n.kind == "link" and not n.runs
    if n.runs:
        struct.pack_into("<I", i, 32, EXTENTS_FL)
        i[40:100] = extent_block(n.runs)
    if fast_link:
        tgt = n.target.encode()
        assert len(tgt) <= 59, (n.path, len(tgt))
        i[40:40 + len(tgt)] = tgt
    struct.pack_into("<I", i, 108, 0)          # i_size_high
    return bytes(i)


def pack_dir_block(items):
    """items: [(ino, name, file_type)] -> one 4096-byte dir block."""
    buf = bytearray(BS)
    off = 0
    last = 0
    for ino, name, ft in items:
        nb = name.encode()
        need = (8 + len(nb) + 3) & ~3
        assert off + need <= BS, (name, off, need)
        last = off
        struct.pack_into("<IHBB", buf, off, ino, need, len(nb), ft)
        buf[off + 8:off + 8 + len(nb)] = nb
        off += need
    struct.pack_into("<H", buf, last + 4, BS - last)   # last entry eats the slack
    return bytes(buf)


def split_dir_items(items):
    blocks = []
    cur, used = [], 0
    for it in items:
        need = (8 + len(it[1].encode()) + 3) & ~3
        if cur and used + need > BS:
            blocks.append(cur)
            cur, used = [], 0
        cur.append(it)
        used += need
    if cur:
        blocks.append(cur)
    return blocks


# --------------------------------------------------------------------------- #
# main
# --------------------------------------------------------------------------- #
def main():
    nodes = load_tar(TAR)
    print("tar nodes: %d (dirs %d, files %d, links %d)" % (
        len(nodes),
        sum(1 for n in nodes.values() if n.kind == "dir"),
        sum(1 for n in nodes.values() if n.kind == "file"),
        sum(1 for n in nodes.values() if n.kind == "link")))

    # ---- inode numbers: 2 = root, everything else from 11 upwards
    order = [""]
    order += sorted((p for p, n in nodes.items() if p and n.kind == "dir"),
                    key=lambda p: (p.count("/"), p))
    order += sorted((p for p, n in nodes.items() if n.kind == "file"))
    order += sorted((p for p, n in nodes.items() if n.kind == "link"))
    next_ino = 11
    for p in order:
        n = nodes[p]
        if p == "":
            n.ino = 2
        else:
            n.ino = next_ino
            next_ino += 1
    if next_ino > 2 + 9 + IPG * NGROUPS:
        raise SystemExit("too many inodes")
    print("inodes: %d..%d" % (2, next_ino - 1))

    # ---- metadata block ranges
    data_start, data_end = [], []
    for g in range(NGROUPS):
        base = g * BPG
        bb = base + 1 + GD_BLOCKS
        ib = bb + 1
        it = ib + 1
        data_start.append(it + ITBL)
        data_end.append(base + BPG)
    alloc = Alloc(data_start, data_end)
    for g in range(NGROUPS):          # metadata blocks
        base = g * BPG
        alloc._mark(base, 1 + GD_BLOCKS + 2 + ITBL)

    # ---- directories: build data blocks then allocate
    dir_blocks = {}
    for p in order:
        n = nodes[p]
        if n.kind != "dir":
            continue
        parent_ino = nodes[n.parent].ino if n.parent else n.ino
        items = [(n.ino, ".", 2), (parent_ino, "..", 2)]
        for c in n.children:
            cn = nodes[c]
            items.append((cn.ino, cn.name, 2 if cn.kind == "dir" else
                          (7 if cn.kind == "link" else 1)))
        blks = [pack_dir_block(b) for b in split_dir_items(items)]
        n.nblocks = len(blks)
        n.size = len(blks) * BS
        n.runs = alloc.alloc(n.nblocks) if n.nblocks else []
        dir_blocks[p] = blks

    # ---- regular files
    for p in order:
        n = nodes[p]
        if n.kind != "file":
            continue
        nb = (n.size + BS - 1) // BS
        n.nblocks = nb
        n.runs = alloc.alloc(nb) if nb else []

    # ---- symlinks (fast if <= 59 bytes, else one data block)
    for p in order:
        n = nodes[p]
        if n.kind != "link":
            continue
        if len(n.target.encode()) > 59:
            n.runs = alloc.alloc(1)
            n.nblocks = 1
        else:
            n.runs = []
            n.nblocks = 0

    # ---- per-group bookkeeping
    used_blocks = alloc.used
    gfree, gused_dirs, gifree = [], [], []
    inode_bits = bytearray(IPG * NGROUPS)      # 1 = in use (index = ino-1)
    for i in range(1, 11):
        inode_bits[i - 1] = 1
    for p in order:
        inode_bits[nodes[p].ino - 1] = 1
    for g in range(NGROUPS):
        base = g * BPG
        used = sum(used_blocks[base:base + BPG])
        gfree.append(BPG - used)
        gifree.append(IPG - sum(inode_bits[g * IPG:(g + 1) * IPG]))
        gused_dirs.append(sum(1 for p in order
                              if nodes[p].kind == "dir" and
                              (nodes[p].ino - 1) // IPG == g))
    total_used = sum(used_blocks)
    total_inodes = IPG * NGROUPS
    free_blocks = TOTAL_BLOCKS - total_used
    free_inodes = total_inodes - sum(inode_bits)
    print("blocks used: %d / %d (free %d), inodes used: %d (free %d)" % (
        total_used, TOTAL_BLOCKS, free_blocks, sum(inode_bits), free_inodes))

    # ---- superblock
    now = int(time.time())
    sb = bytearray(1024)
    struct.pack_into("<I", sb, 0x00, total_inodes)
    struct.pack_into("<I", sb, 0x04, TOTAL_BLOCKS)
    struct.pack_into("<I", sb, 0x08, 0)
    struct.pack_into("<I", sb, 0x0C, free_blocks)
    struct.pack_into("<I", sb, 0x10, free_inodes)
    struct.pack_into("<I", sb, 0x14, 0)
    struct.pack_into("<I", sb, 0x18, 2)                 # 4096
    struct.pack_into("<I", sb, 0x1C, 2)
    struct.pack_into("<I", sb, 0x20, BPG)
    struct.pack_into("<I", sb, 0x24, BPG)
    struct.pack_into("<I", sb, 0x28, IPG)
    struct.pack_into("<I", sb, 0x2C, now)
    struct.pack_into("<I", sb, 0x30, now)
    struct.pack_into("<H", sb, 0x34, 0)
    struct.pack_into("<h", sb, 0x36, -1)
    struct.pack_into("<H", sb, 0x38, 0xEF53)
    struct.pack_into("<H", sb, 0x3A, 1)                 # clean
    struct.pack_into("<H", sb, 0x3C, 1)                 # continue on error
    struct.pack_into("<H", sb, 0x3E, 0)
    struct.pack_into("<I", sb, 0x40, now)
    struct.pack_into("<I", sb, 0x44, 0)
    struct.pack_into("<I", sb, 0x48, 0)
    struct.pack_into("<I", sb, 0x4C, 1)                 # dynamic rev
    struct.pack_into("<H", sb, 0x50, 0)
    struct.pack_into("<H", sb, 0x52, 0)
    struct.pack_into("<I", sb, 0x54, 11)
    struct.pack_into("<H", sb, 0x58, ISZ)
    struct.pack_into("<H", sb, 0x5A, 0)
    struct.pack_into("<I", sb, 0x5C, FEATURE_COMPAT)
    struct.pack_into("<I", sb, 0x60, FEATURE_INCOMPAT)
    struct.pack_into("<I", sb, 0x64, FEATURE_RO_COMPAT)
    sb[0x68:0x78] = UUID.bytes
    sb[0x78:0x88] = b"system".ljust(16, b"\x00")
    struct.pack_into("<H", sb, 0xFE, 0)                 # desc_size (32B)
    struct.pack_into("<I", sb, 0x100, 0)
    struct.pack_into("<I", sb, 0x104, 0)
    struct.pack_into("<I", sb, 0x108, now)              # mkfs_time

    # ---- group descriptors (32 bytes each, no checksums)
    gdt = bytearray(GD_BLOCKS * BS)
    for g in range(NGROUPS):
        off = g * 32
        bb = g * BPG + 1 + GD_BLOCKS
        ib = bb + 1
        it = ib + 1
        struct.pack_into("<III", gdt, off, bb, ib, it)
        struct.pack_into("<HHH", gdt, off + 12, gfree[g], gifree[g], gused_dirs[g])
        struct.pack_into("<H", gdt, off + 18, 0)

    # ---- write image
    print("writing %s ..." % OUT)
    with open(OUT, "wb") as f:
        f.truncate(TOTAL_BLOCKS * BS)

        def w(block, data):
            f.seek(block * BS)
            f.write(data)

        for g in range(NGROUPS):
            base = g * BPG
            # superblock copy at base*BS + 1024
            f.seek(base * BS + 1024)
            f.write(sb)
            w(base + 1, gdt)
            # block bitmap
            bm = bytearray(BS)
            for k in range(BPG):
                if used_blocks[base + k]:
                    bm[k >> 3] |= 1 << (k & 7)
            w(base + 1 + GD_BLOCKS, bm)
            # inode bitmap
            im = bytearray(BS)
            for k in range(IPG):
                if inode_bits[g * IPG + k]:
                    im[k >> 3] |= 1 << (k & 7)
            w(base + 2 + GD_BLOCKS, im)

        # inode tables
        itable = {}
        for p in order:
            n = nodes[p]
            if n.kind == "dir":
                links = 2 + sum(1 for c in n.children if nodes[c].kind == "dir")
            else:
                links = 1
            itable[n.ino] = build_inode(n, links)
        for g in range(NGROUPS):
            base = g * BPG
            it_start = base + 3 + GD_BLOCKS
            tbl = bytearray(ITBL * BS)
            any_ino = False
            for k in range(IPG):
                ino = g * IPG + k + 1
                if ino in itable:
                    tbl[k * ISZ:(k + 1) * ISZ] = itable[ino]
                    any_ino = True
            if any_ino:
                w(it_start, bytes(tbl))

        # directory blocks
        for p in order:
            n = nodes[p]
            if n.kind != "dir":
                continue
            bi = 0
            for start, ln in n.runs:
                for _ in range(ln):
                    w(start + _, dir_blocks[p][bi])
                    bi += 1
            assert bi == len(dir_blocks[p]), (p, bi, len(dir_blocks[p]))

        # long symlink targets (single block each)
        for p in order:
            n = nodes[p]
            if n.kind == "link" and n.runs:
                start, ln = n.runs[0]
                f.seek(start * BS)
                f.write(n.target.encode())

        # file data (stream straight out of the tar)
        with tarfile.open(TAR) as tf:
            for m in tf:
                name = m.name
                while name.startswith("./"):
                    name = name[2:]
                name = name.strip("/")
                n = nodes.get(name)
                if n is None or n.kind != "file" or not n.runs:
                    continue
                src = tf.extractfile(m)
                if src is None:
                    raise SystemExit("cannot read %s from tar" % name)
                left = n.size
                for start, ln in n.runs:
                    f.seek(start * BS)
                    for _ in range(ln):
                        chunk = src.read(min(BS, left)) if left > 0 else b""
                        if left > 0:
                            f.write(chunk)
                            left -= len(chunk)
                        if left <= 0:
                            break
                    if left <= 0:
                        break
                if left != 0:
                    raise SystemExit("short read for %s (%d bytes left)" % (name, left))
    print("done:", OUT, os.path.getsize(OUT), "bytes")


if __name__ == "__main__":
    main()
