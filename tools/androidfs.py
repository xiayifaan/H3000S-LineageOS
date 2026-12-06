"""Minimal read-only helpers: Android boot image parsing, sparse image mapping,
ext4 read-only filesystem access, cpio.gz ramdisk listing."""
import gzip, io, os, struct, sys

# ---------------- sparse ----------------
SPARSE_MAGIC = 0xED26FF3A

class SparseMap:
    """Maps expanded (virtual) byte offsets to file offsets / fill values."""
    def __init__(self, path):
        self.path = path
        self.fh = open(path, 'rb')
        hdr = self.fh.read(28)
        (magic, major, minor, fhs, chs, blk, total_blks, total_chunks,
         csum) = struct.unpack('<IHHHHIIII', hdr)
        assert magic == SPARSE_MAGIC, hex(magic)
        self.blk = blk
        self.total_blks = total_blks
        self.total_chunks = total_chunks
        self.size = total_blks * blk
        self.chunks = []   # (expanded_start_byte, len_bytes, kind, file_off|fillbytes)
        pos = fhs
        exp = 0
        for _ in range(total_chunks):
            self.fh.seek(pos)
            ch = self.fh.read(chs)
            ctype, _res, cblocks, ctotal = struct.unpack('<HHII', ch)
            body = pos + chs
            nbytes = cblocks * blk
            if ctype == 0xCAC1:      # raw
                self.chunks.append((exp, nbytes, 'raw', body))
                pos = body + nbytes
            elif ctype == 0xCAC2:    # fill
                self.fh.seek(body)
                fill = self.fh.read(4)
                self.chunks.append((exp, nbytes, 'fill', fill))
                pos = body + 4
            elif ctype == 0xCAC3:    # don't care
                self.chunks.append((exp, nbytes, 'zero', None))
                pos = body
            elif ctype == 0xCAC4:    # crc32
                self.chunks.append((exp, 0, 'crc', None))
                pos = body + 4
            else:
                raise ValueError('unknown chunk type %#x at %d' % (ctype, pos))
            exp += nbytes
            if ctotal != nbytes // blk + 1:
                self.bad_chunks = getattr(self, 'bad_chunks', 0) + 1
        self.index = [(c[0], c[1]) for c in self.chunks]

    def read(self, off, size):
        out = bytearray()
        while size > 0:
            # find chunk containing off
            lo, hi = 0, len(self.chunks) - 1
            found = None
            while lo <= hi:
                mid = (lo + hi) // 2
                s, n = self.index[mid]
                if off < s:
                    hi = mid - 1
                elif off >= s + max(n, 1):
                    lo = mid + 1
                else:
                    found = mid
                    break
            if found is None:
                # gap -> zeros
                out.append(0)
                off += 1
                size -= 1
                continue
            s, n, kind, extra = self.chunks[found]
            rel = off - s
            take = min(size, n - rel)
            if kind == 'raw':
                self.fh.seek(extra + rel)
                out += self.fh.read(take)
            elif kind == 'fill':
                pat = extra
                reps = (take + 3) // 4 + 1
                out += (pat * reps)[:take]
            else:
                out += b'\x00' * take
            off += take
            size -= take
        return bytes(out)

    def close(self):
        self.fh.close()


class RawFile:
    def __init__(self, path):
        self.fh = open(path, 'rb')
        self.size = os.path.getsize(path)
    def read(self, off, size):
        self.fh.seek(off)
        return self.fh.read(size)
    def close(self):
        self.fh.close()


# ---------------- ext4 ----------------
class Ext4:
    def __init__(self, dev):
        self.dev = dev
        sb = dev.read(1024, 1024)
        if sb[0x38:0x3a] != b'\x53\xef':
            raise ValueError('not ext4')
        u32 = lambda o: struct.unpack_from('<I', sb, o)[0]
        u16 = lambda o: struct.unpack_from('<H', sb, o)[0]
        self.inodes_count = u32(0x0)
        self.blocks_count = u32(0x4) | (u32(0x150) << 32)
        self.first_data_block = u32(0x14)
        self.log_bs = u32(0x18)
        self.bs = 1024 << self.log_bs
        self.blocks_per_group = u32(0x20)
        self.inodes_per_group = u32(0x28)
        self.inode_size = u16(0x58)
        self.rev_level = u32(0x4c)
        self.compat = u32(0x5c); self.incompat = u32(0x60); self.ro_compat = u32(0x64)
        # s_desc_size may legitimately be 0 on non-64bit filesystems even at
        # rev_level 1; fall back to the classic 32-byte descriptor.
        self.desc_size = u16(0xfe) or (64 if (self.incompat & 0x80) else 32)
        self.uuid = sb[0x68:0x68+16]
        self.volume_name = sb[0x78:0x88].split(b'\x00')[0].decode('utf-8', 'replace')
        self.feat_incompat_64bit = bool(self.incompat & 0x80)
        self.feat_incompat_extents = bool(self.incompat & 0x40)
        self.feat_incompat_filetype = bool(self.incompat & 0x2)
        self.feat_meta_bg = bool(self.incompat & 0x10)
        self.gdt_off = (self.first_data_block + 1) * self.bs
        self._load_gdt()

    def _load_gdt(self):
        ngroups = (self.blocks_count + self.blocks_per_group - 1) // self.blocks_per_group
        self.ngroups = ngroups
        need = ngroups * self.desc_size
        raw = self.dev.read(self.gdt_off, need)
        self.groups = []
        for i in range(ngroups):
            d = raw[i*self.desc_size:(i+1)*self.desc_size]
            blk_bitmap = struct.unpack_from('<I', d, 0x0)[0]
            inode_bitmap = struct.unpack_from('<I', d, 0x4)[0]
            inode_table = struct.unpack_from('<I', d, 0x8)[0]
            if self.desc_size >= 64:
                inode_table |= struct.unpack_from('<I', d, 0x28)[0] << 32
            self.groups.append((blk_bitmap, inode_bitmap, inode_table))

    def inode(self, ino):
        g = (ino - 1) // self.inodes_per_group
        idx = (ino - 1) % self.inodes_per_group
        base = self.groups[g][2] * self.bs + idx * self.inode_size
        raw = self.dev.read(base, self.inode_size)
        return Inode(self, raw, ino)

    # ---- block mapping ----
    def _extent_tree(self, node, out, depth_limit=6):
        magic, entries, maxe, depth = struct.unpack_from('<HHHH', node, 0)
        if magic != 0xF30A:
            return
        for i in range(entries):
            o = 12 + i * 12
            if depth == 0:
                ee_block, ee_len, ee_start_hi, ee_start_lo = struct.unpack_from('<IHHI', node, o)
                out.append((ee_block, ee_len if ee_len <= 32768 else ee_len - 32768, (ee_start_hi << 32) | ee_start_lo))
            else:
                # extent-tree index: ei_block(4) ei_leaf_lo(4) ei_leaf_hi(2) ei_unused(2)
                ei_block, leaf_lo, leaf_hi, _unused = struct.unpack_from('<IIHH', node, o)
                child = (leaf_hi << 32) | leaf_lo
                self._extent_tree(self.dev.read(child * self.bs, self.bs), out, depth_limit - 1)

    def extent_map(self, inode):
        ext = []
        self._extent_tree(inode.i_block[:60], ext)
        return ext

    def iter_blocks(self, inode):
        """yield (logical_block_start, physical_block_start, count)"""
        if self.feat_incompat_extents and (inode.i_flags & 0x80000):
            for eb, ln, st in self.extent_map(inode):
                yield eb, st, ln
        else:
            # legacy: 12 direct + 1 indirect + 1 double + 1 triple
            ptrs = struct.unpack_from('<15I', inode.i_block, 0)
            for i in range(12):
                if ptrs[i]:
                    yield i, ptrs[i], 1
            # (indirect pointers not implemented; not needed for /system)

    def read_inode(self, inode, offset=0, size=None):
        total = inode.size
        if size is None:
            size = total - offset
        size = max(0, min(size, total - offset))
        out = bytearray()
        end = offset + size
        # build block intervals
        for lb, pb, cnt in self.iter_blocks(inode):
            b_start = lb * self.bs
            b_end = b_start + cnt * self.bs
            if b_end <= offset or b_start >= end:
                continue
            s = max(b_start, offset)
            e = min(b_end, end)
            phys = pb * self.bs + (s - b_start)
            out += self.dev.read(phys, e - s)
        if len(out) < size:
            out += b'\x00' * (size - len(out))
        return bytes(out)


class Inode:
    def __init__(self, fs, raw, ino):
        self.fs = fs; self.raw = raw; self.ino = ino
        self.mode = struct.unpack_from('<H', raw, 0x0)[0]
        self.size = struct.unpack_from('<I', raw, 0x4)[0]
        if fs.incompat & 0x400:  # extra? no; use i_size_high at 0x6c for regular files
            pass
        self.size |= struct.unpack_from('<I', raw, 0x6c)[0] << 32
        self.i_flags = struct.unpack_from('<I', raw, 0x20)[0]
        self.i_block = raw[0x28:0x28+60]
        self.links = struct.unpack_from('<H', raw, 0x1a)[0]
        self.uid = struct.unpack_from('<H', raw, 0x2)[0]
        self.gid = struct.unpack_from('<H', raw, 0x18)[0]
        self.atime, self.ctime, self.mtime = struct.unpack_from('<III', raw, 0x8)

    @property
    def is_dir(self): return (self.mode & 0xF000) == 0x4000
    @property
    def is_reg(self): return (self.mode & 0xF000) == 0x8000
    @property
    def is_link(self): return (self.mode & 0xF000) == 0xA000
    @property
    def perm(self): return self.mode & 0o7777

    def data(self, off=0, size=None):
        if self.is_link and self.size < 60:
            return self.i_block[:self.size]
        return self.fs.read_inode(self, off, size)

    def listdir(self):
        d = self.data()
        out = []
        p = 0
        while p < len(d):
            if p + 8 > len(d):
                break
            ino, rec_len, name_len, ftype = struct.unpack_from('<IHBB', d, p)
            if rec_len < 8:
                break
            name = d[p+8:p+8+name_len]
            if ino and name not in (b'.', b'..'):
                out.append((name.decode('utf-8', 'replace'), ino, ftype))
            p += rec_len
        return out


class FsTree:
    def __init__(self, dev):
        self.fs = Ext4(dev)
        self.root = self.fs.inode(2)

    def lookup(self, path):
        ino = 2
        node = self.root
        for part in [p for p in path.split('/') if p]:
            if not node.is_dir:
                return None
            found = None
            for name, i, t in node.listdir():
                if name == part:
                    found = i
                    break
            if found is None:
                return None
            node = self.fs.inode(found)
        return node

    def walk(self, path='/', depth=0):
        node = self.lookup(path)
        yield path or '/', node
        if node and node.is_dir and depth < 20:
            for name, i, t in sorted(node.listdir()):
                child = path.rstrip('/') + '/' + name
                yield from self.walk(child, depth + 1)


# ---------------- cpio ----------------
def cpio_list(data):
    out = []
    p = 0
    while True:
        if data[p:p+6] == b'070701' or data[p:p+6] == b'070702':
            hdr = data[p:p+110]
            fields = [int(hdr[6+i*8:14+i*8], 16) for i in range(13)]
            ino, mode, uid, gid, nlink, mtime, filesize, devmajor, devminor, rdevmaj, rdevmin, namesize, chksum = fields
            name = data[p+110:p+110+namesize-1].decode('utf-8', 'replace')
            hdrlen = 110 + namesize
            hdrlen += (4 - hdrlen % 4) % 4
            body = data[p+hdrlen:p+hdrlen+filesize]
            pad = (4 - filesize % 4) % 4
            p += hdrlen + filesize + pad
            if name == 'TRAILER!!!':
                break
            out.append((name, mode, uid, gid, filesize, body))
        else:
            break
    return out
