#!/usr/bin/env python3
"""Turn cappu 15.1's block-OTA images (system + vendor) back into a tar.

Why a tar and not "just dd the image"
-------------------------------------
The 15.1 OTA ships `system.new.dat.br` / `vendor.new.dat.br`, i.e. raw ext4
images.  Our own builder (mk_system14_img.py) consumes a *tar* because that is
how the 14.1 updater-script transported modes/uid/gid/symlinks.  So this script
walks the two ext4 images and re-emits them as one GNU tar, which gives us:

  * exact per-inode mode / uid / gid / symlink target (taken from the image,
    not guessed from any script);
  * a single input file we can hand to the 15.1 image builder;
  * the chance to *merge* the vendor partition into `/system/vendor`, because
    this tablet has no `cust` partition (the 15.1 updater-script writes vendor
    to `by-name/cust`, which does not exist here).

Usage:
    python ext4_to_tar.py <system.img> <vendor.img> <out.tar>

`system.img` / `vendor.img` may be raw ext4; sparse images are handled through
androidfs.SparseMap.
"""
import sys
import tarfile
import time

sys.path.insert(0, r"D:\Deepseek\tools")
import androidfs as A  # noqa: E402

MTIME = 1700000000
CHUNK = 1 << 20


def open_tree(path):
    with open(path, "rb") as f:
        head = f.read(4)
    if head[:2] == b"\x3a\xff" or head[:4] in (b"\x3a\xff\x26\xed",):
        return A.FsTree(A.SparseMap(path))
    try:
        return A.FsTree(A.RawFile(path))
    except ValueError:
        return A.FsTree(A.SparseMap(path))


class InodeReader:
    """Minimal file-like object over an ext4 inode, for tarfile.addfile()."""

    def __init__(self, node):
        self.node = node
        self.off = 0

    def read(self, size=-1):
        left = self.node.size - self.off
        if left <= 0:
            return b""
        if size is None or size < 0:
            size = left
        size = min(size, left, CHUNK)
        data = self.node.data(self.off, size)
        self.off += len(data)
        return data

    def tell(self):
        return self.off


def emit(tf, rel, node):
    ti = tarfile.TarInfo(rel)
    ti.mtime = MTIME
    ti.uid = node.uid
    ti.gid = node.gid
    ti.mode = node.perm
    if node.is_dir:
        ti.type = tarfile.DIRTYPE
        ti.size = 0
        tf.addfile(ti)
        return
    if node.is_link:
        ti.type = tarfile.SYMTYPE
        ti.linkname = node.data().decode("utf-8", "replace")
        ti.size = 0
        tf.addfile(ti)
        return
    ti.type = tarfile.REGTYPE
    ti.size = node.size
    tf.addfile(ti, InodeReader(node))


def main():
    src_sys, src_ven, out = sys.argv[1], sys.argv[2], sys.argv[3]
    t0 = time.time()

    t_sys = open_tree(src_sys)
    t_ven = open_tree(src_ven)

    files = 0
    data = 0
    with tarfile.open(out, "w", format=tarfile.GNU_FORMAT) as tf:
        # 1) system tree, minus the top-level `vendor` symlink (it points at the
        #    real /vendor partition; we turn that into a real directory below).
        for path, node in t_sys.walk("/"):
            if path == "/":
                continue
            rel = path.lstrip("/")
            if rel == "vendor":
                continue
            emit(tf, rel, node)
            if node.is_reg:
                files += 1
                data += node.size

        # 2) vendor tree merged into /vendor (a real directory this time).
        root = t_ven.lookup("/")
        vdir = tarfile.TarInfo("vendor")
        vdir.type = tarfile.DIRTYPE
        vdir.mode = 0o755
        vdir.uid = 0
        vdir.gid = 0
        vdir.mtime = MTIME
        tf.addfile(vdir)
        for path, node in t_ven.walk("/"):
            if path == "/":
                continue
            rel = "vendor/" + path.lstrip("/")
            emit(tf, rel, node)
            if node.is_reg:
                files += 1
                data += node.size

    import os
    print("wrote %s  %.1f MiB  (%d files, %.1f MiB payload, %.1fs)"
          % (out, os.path.getsize(out) / 1048576.0, files, data / 1048576.0, time.time() - t0))


if __name__ == "__main__":
    main()
