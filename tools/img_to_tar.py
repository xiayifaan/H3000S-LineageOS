import sys, tarfile, time
sys.path.insert(0, r"D:\Deepseek\tools")
import androidfs as A
from ext4_to_tar import emit, open_tree

def main():
    src, out = sys.argv[1], sys.argv[2]
    t0 = time.time()
    t = open_tree(src)
    n = 0
    with tarfile.open(out, "w", format=tarfile.GNU_FORMAT) as tf:
        for path, node in t.walk("/"):
            if path == "/":
                continue
            emit(tf, path.lstrip("/"), node)
            n += 1
    print("wrote %s  %.1f MiB  (%d entries, %.1fs)" % (out, __import__("os").path.getsize(out)/1048576.0, n, time.time()-t0))

main()