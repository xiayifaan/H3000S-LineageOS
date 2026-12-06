"""Wrap a raw ext4 image in Android's sparse format.

Why: the Windows platform-tools `fastboot.exe` is a 32-bit binary, so it cannot
map the whole 2.5 GB system image (it dies with std::bad_alloc before sending a
single byte).  A sparse image of the same filesystem is ~1 GB (only 231k of
655k blocks are non-zero), which fits, and fastboot streams sparse images chunk
by chunk instead of mapping them.

Usage: mk_sparse.py <raw.img> <out.simg> [--blk 4096]

Format (libsparse):
  file header 28 B : magic 0xED26FF3A, major 1, minor 0, file_hdr_sz 28,
                     chunk_hdr_sz 12, blk_sz, total_blks, total_chunks, csum 0
  chunk header 12 B: type, reserved(=chunk total size incl header), chunk_blks,
                     total_sz (same as reserved)
  types: 0xCAC1 raw (followed by data), 0xCAC2 fill (4-byte word follows)
"""
import struct
import sys

MAGIC = 0xED26FF3A
CHUNK_RAW = 0xCAC1
CHUNK_FILL = 0xCAC2


def main():
    src, dst = sys.argv[1], sys.argv[2]
    blk = 4096
    if "--blk" in sys.argv:
        blk = int(sys.argv[sys.argv.index("--blk") + 1])

    data = open(src, "rb").read()
    if len(data) % blk:
        raise SystemExit("image size not a multiple of %d" % blk)
    nblk = len(data) // blk

    # First pass: classify every block as zero / non-zero and group runs.
    runs = []          # (kind, start_block, count)
    zero = b"\x00" * blk
    i = 0
    while i < nblk:
        b = data[i * blk:(i + 1) * blk]
        is_zero = (b == zero)
        j = i + 1
        while j < nblk:
            nb = data[j * blk:(j + 1) * blk]
            if (nb == zero) != is_zero:
                break
            j += 1
        runs.append(("fill" if is_zero else "raw", i, j - i))
        i = j

    chunks = len(runs)
    print("blocks %d, runs/chunks %d" % (nblk, chunks), flush=True)

    with open(dst, "wb") as f:
        f.write(struct.pack("<IHHHHIIII", MAGIC, 1, 0, 28, 12, blk,
                            nblk, chunks, 0))
        todo = 0
        for kind, start, count in runs:
            if kind == "fill":
                f.write(struct.pack("<HHII", CHUNK_FILL, 0, count, 12 + 4))
                f.write(b"\x00\x00\x00\x00")
            else:
                size = count * blk
                f.write(struct.pack("<HHII", CHUNK_RAW, 0, count, 12 + size))
                f.write(data[start * blk:(start + count) * blk])
            todo += count
        assert todo == nblk
    print("wrote %s (%d bytes)" % (dst, __import__("os").path.getsize(dst)))


if __name__ == "__main__":
    main()
