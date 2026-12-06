"""Minimal ext4 image builder (no journal, no checksums, extents)."""
import struct, time, math

BS = 4096
BPG = 32768            # blocks per group (max for 4K)
INODE_SIZE = 256
INODES_PER_BLOCK = BS // INODE_SIZE
ITIME = 1700000000

FEATURE_COMPAT = 0x0
FEATURE_INCOMPAT = 0x2 | 0x40          # FILETYPE | EXTENTS
FEATURE_RO_COMPAT = 0x1 | 0x2          # SPARSE_SUPER? no -> keep 0 ; LARGE_FILE

def _u16(v): return struct.pack("<H", v)
def _u32(v): return struct.pack("<I", v)

class Node:
    __slots__ = ("path", "name", "kind", "mode", "uid", "gid", "size", "data", "target",
                 "ino", "parent", "blocks", "start", "children")
    def __init__(self, path, kind, mode=0o100644, uid=0, gid=0, size=0, data=None, target=None):
        self.path = path; self.name = path.rsplit("/", 1)[-1] or "/"
        self.kind = kind; self.mode = mode; self.uid = uid; self.gid = gid
        self.size = size; self.data = data; self.target = target
        self.ino = 0; self.parent = None; self.blocks = 0; self.start = 0; self.children = []

class Builder:
    def __init__(self, total_blocks, inodes_per_group=1024):
        self.nodes = []
        self.total_blocks = total_blocks
        self.ipg = inodes_per_group
        self.groups = math.ceil(total_blocks / BPG)
        assert self.ipg % INODES_PER_BLOCK == 0
        self.itable_blocks = self.ipg * INODE_SIZE // BS

    def add(self, path, kind, **kw):
        n = Node(path, kind, **kw)
        self.nodes.append(n)
        return n

    def _assign_inodes(self):
        self.by_path = {n.path: n for n in self.nodes}
        idx = 11  # first usable inode
        for n in self.nodes:
            n.ino = idx; idx += 1
        return idx - 11

    def _dir_blocks(self, n):
        need = 24  # "." and ".." entries (12 + 12)
        for c in n.children:
            nl = len(c.name.encode())
            need += (8 + nl + 3) & ~3
        return max(1, (need + BS - 1) // BS)

    def build(self):
        self._assign_inodes()
        # map parent
        for n in self.nodes:
            n.children = []
            if n.path != "/":
                p = self.by_path.get(n.path.rsplit("/", 1)[0] or "/")
                n.parent = p
        for n in self.nodes:
            if n.children or n.kind == "dir":
                n.children = [c for c in self.nodes if c.parent is n]
        # per-group metadata layout
        self.meta_blocks = []   # blocks used by metadata
        free = []
        for g in range(self.groups):
            gs = g * BPG
            # sb + gdt (1 block each), bbitmap, ibitmap, itable
            self.meta_blocks.extend([gs, gs + 1, gs + 2, gs + 3])
            it = gs + 4
            self.meta_blocks.extend(range(it, it + self.itable_blocks))
            data_start = it + self.itable_blocks
            data_end = min(gs + BPG, self.total_blocks)
            free.extend(range(data_start, data_end))
        self._free = free
        self._free_i = 0
        # allocate
        for n in self.nodes:
            if n.kind == "dir":
                n.blocks = self._dir_blocks(n)
            elif n.kind == "file":
                n.blocks = (n.size + BS - 1) // BS
            elif n.kind == "link":
                n.blocks = 0 if len(n.target.encode()) <= 59 else 1
            if n.blocks:
                n.start = self._alloc(n.blocks)
        self._write_bitmaps()
        self._write_inodes()
        self._write_dirs()
        self._write_files()
        return self._finish()

    def _alloc(self, nb):
        start = self._free[self._free_i]
        # ensure contiguous
        assert self._free[self._free_i + nb - 1] == start + nb - 1
        self._free_i += nb
        return start

    # ---------- emit ----------
    def _finish(self):
        img = bytearray(self.total_blocks * BS)
        self.img = img
        self._sb_off = 1024
        self._write_superblocks()
        return bytes(img)

    def _write_superblocks(self):
        sb = bytearray(1024)
        used = self._free_i
        free_b = self.total_blocks - used - len(self.meta_blocks)
        total_inodes = self.groups * self.ipg
        struct.pack_into("<I", sb, 0x00, total_inodes)
        struct.pack_into("<I", sb, 0x04, self.total_blocks)
        struct.pack_into("<I", sb, 0x08, 0)              # reserved
        struct.pack_into("<I", sb, 0x0c, free_b)
        struct.pack_into("<I", sb, 0x10, total_inodes - len(self.nodes))
        struct.pack_into("<I", sb, 0x14, 0)              # first_data_block
        struct.pack_into("<I", sb, 0x18, 2)              # log_block_size -> 4096
        struct.pack_into("<I", sb, 0x1c, 2)              # log_cluster_size
        struct.pack_into("<I", sb, 0x20, BPG)
        struct.pack_into("<I", sb, 0x24, BPG)
        struct.pack_into("<I", sb, 0x28, self.ipg)
        struct.pack_into("<I", sb, 0x2c, ITIME)          # mtime
        struct.pack_into("<I", sb, 0x30, ITIME)          # wtime
        struct.pack_into("<H", sb, 0x34, 0)              # mnt_count
        struct.pack_into("<H", sb, 0x36, 0xffff)         # max_mnt_count
        struct.pack_into("<H", sb, 0x38, 0xef53)         # magic
        struct.pack_into("<H", sb, 0x3a, 1)              # state clean
        struct.pack_into("<H", sb, 0x3c, 1)              # errors continue
        struct.pack_into("<H", sb, 0x3e, 0)              # minor rev
        struct.pack_into("<I", sb, 0x40, ITIME)          # lastcheck
        struct.pack_into("<I", sb, 0x44, 0)              # checkinterval
        struct.pack_into("<I", sb, 0x48, 0)              # creator_os
        struct.pack_into("<I", sb, 0x4c, 1)              # rev_level dynamic
        struct.pack_into("<H", sb, 0x50, 0)              # def_resuid
        struct.pack_into("<H", sb, 0x52, 0)              # def_resgid
        struct.pack_into("<I", sb, 0x54, 11)             # first_ino
        struct.pack_into("<H", sb, 0x58, INODE_SIZE)
        struct.pack_into("<H", sb, 0x5a, 0)              # block_group_nr
        struct.pack_into("<I", sb, 0x5c, FEATURE_COMPAT)
        struct.pack_into("<I", sb, 0x60, FEATURE_INCOMPAT)
        struct.pack_into("<I", sb, 0x64, 0x1 | 0x2)      # ro_compat: sparse_super+large_file
        img = self.img
        for g in range(self.groups):
            base = g * BPG * BS
            img[base + 1024: base + 2048] = sb
            gd = self._group_descriptors()
            img[base + BS: base + BS + len(gd)] = gd
        # group 0 superblock at 1024 (already covered by base=0)

    def _group_descriptors(self):
        out = bytearray()
        for g in range(self.groups):
            gs = g * BPG
            out += _u32(gs + 2)                  # block bitmap
            out += _u32(gs + 3)                  # inode bitmap
            out += _u32(gs + 4)                  # inode table
            out += _u16(self._gfree[g])          # free blocks
            out += _u16(self._gifree[g])         # free inodes
            out += _u16(self._gdirs[g])          # used dirs
            out += _u16(0)                       # flags
            out += _u32(0)                       # exclude bitmap
            out += _u16(0) + _u16(0) + _u16(0) + _u16(0)
        return bytes(out)

    def _write_bitmaps(self):
        self._gfree = []; self._gifree = []; self._gdirs = []
        bb = [bytearray(BS) for _ in range(self.groups)]
        ib = [bytearray(BS) for _ in range(self.groups)]
        for b in self.meta_blocks:
            g = b // BPG; idx = b % BPG
            bb[g][idx >> 3] |= 1 << (idx & 7)
        for n in self.nodes:
            for k in range(n.blocks):
                b = n.start + k; g = b // BPG; idx = b % BPG
                bb[g][idx >> 3] |= 1 << (idx & 7)
            gi = (n.ino - 1) // self.ipg; idx = (n.ino - 1) % self.ipg
            ib[gi][idx >> 3] |= 1 << (idx & 7)
        for g in range(self.groups):
            gs = g * BPG; end = min(gs + BPG, self.total_blocks)
            used = sum(bin(x).count("1") for x in bb[g])
            self._gfree.append((end - gs) - used)
            self._gifree.append(self.ipg - sum(bin(x).count("1") for x in ib[g]))
            self._gdirs.append(0)
        img = self.img
        for g in range(self.groups):
            img[(g * BPG + 2) * BS:(g * BPG + 3) * BS] = bb[g]
            img[(g * BPG + 3) * BS:(g * BPG + 4) * BS] = ib[g]

    def _write_inodes(self):
        for n in self.nodes:
            gi = (n.ino - 1) // self.ipg; idx = (n.ino - 1) % self.ipg
            blk = gi * BPG + 4 + (idx * INODE_SIZE) // BS
            off = blk * BS + (idx * INODE_SIZE) % BS
            ib = bytearray(INODE_SIZE)
            mode = n.mode
            if n.kind == "dir": mode = 0o40755
            elif n.kind == "link": mode = 0o120777
            struct.pack_into("<H", ib, 0, mode & 0xffff)
            struct.pack_into("<H", ib, 2, n.uid & 0xffff)
            struct.pack_into("<I", ib, 4, n.size & 0xffffffff)
            struct.pack_into("<I", ib, 8, ITIME); struct.pack_into("<I", ib, 12, ITIME)
            struct.pack_into("<I", ib, 16, ITIME)
            struct.pack_into("<H", ib, 26, n.gid & 0xffff)
            struct.pack_into("<H", ib, 28, 1)          # links
            struct.pack_into("<I", ib, 32, n.blocks * 8)
            struct.pack_into("<I", ib, 108, n.parent.ino if n.parent else n.ino)  # dtime slot unused; parent for dirs placed later
            if n.kind == "dir" and n.parent:
                struct.pack_into("<I", ib, 108, 0)
                struct.pack_into("<I", ib, 104, 2)     # also keep in block area? placeholder
            if n.kind == "link" and n.blocks == 0:
                t = n.target.encode()
                struct.pack_into("<H", ib, 40, 0)      # extents off for fast symlink
                ib[40:40 + len(t)] = t
            elif n.blocks:
                ext = n.start
                struct.pack_into("<H", ib, 40, 0xF30A)  # magic
                struct.pack_into("<H", ib, 42, 1)       # entries
                struct.pack_into("<H", ib, 44, 4)       # max
                struct.pack_into("<H", ib, 46, 0)       # depth
                struct.pack_into("<I", ib, 48, 0)       # generation
                struct.pack_into("<I", ib, 52, 0)       # ee_block
                struct.pack_into("<H", ib, 56, n.blocks)  # ee_len
                struct.pack_into("<H", ib, 58, (ext >> 16) & 0xffff)
                struct.pack_into("<I", ib, 60, ext & 0xffff)
            img = self.img
            img[off:off + INODE_SIZE] = ib

    def _write_dirs(self):
        for n in self.nodes:
            if n.kind != "dir": continue
            cap = n.blocks * BS
            buf = bytearray(cap)
            pos = 0
            entries = [(".", n.ino, 2), ("..", (n.parent.ino if n.parent else n.ino), 2)]
            entries += [(c.name, c.ino, 2 if c.kind == "dir" else (7 if c.kind == "link" else 1)) for c in n.children]
            for i, (name, ino, ft) in enumerate(entries):
                nb = name.encode()
                need = (8 + len(nb) + 3) & ~3
                if i == len(entries) - 1:
                    reclen = cap - pos
                else:
                    reclen = need
                struct.pack_into("<I", buf, pos, ino)
                struct.pack_into("<H", buf, pos + 4, reclen)
                buf[pos + 6] = len(nb); buf[pos + 7] = ft
                buf[pos + 8:pos + 8 + len(nb)] = nb
                pos += reclen
            img = self.img
            img[n.start * BS:(n.start + n.blocks) * BS] = buf

    def _write_files(self):
        for n in self.nodes:
            if n.kind != "file" or not n.blocks: continue
            data = n.data() if callable(n.data) else n.data
            img = self.img
            img[n.start * BS:n.start * BS + len(data)] = data