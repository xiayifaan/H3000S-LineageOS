"""Minimal Android resources.arsc reader (read-only) for offline APK resource analysis.

Supports: string pools (UTF-8/UTF-16), packages, type specs, simple + complex entries.
Provides name-keyed access so resources can be matched across builds by (type, key) name.
"""
import struct


class StringPool:
    def __init__(self, buf, off):
        self.buf = buf
        (self.type, self.header_size, self.size, self.string_count, self.style_count,
         self.flags, self.strings_start, self.styles_start) = struct.unpack_from('<HHIIIIII', buf, off)
        assert self.type == 0x0001, hex(self.type)
        self.utf8 = bool(self.flags & 0x100)
        self.off = off
        self._cache = {}

    def get(self, idx):
        if idx in self._cache:
            return self._cache[idx]
        base = self.off + self.strings_start
        p = base + struct.unpack_from('<I', self.buf, self.off + self.header_size + idx * 4)[0]
        if self.utf8:
            # two lengths (chars, bytes) encoded as varint
            n = self.buf[p]
            if n & 0x80:
                n = ((n & 0x7F) << 8) | self.buf[p + 1]
                p += 2
            else:
                p += 1
            blen = self.buf[p]
            if blen & 0x80:
                blen = ((blen & 0x7F) << 8) | self.buf[p + 1]
                p += 2
            else:
                p += 1
            s = self.buf[p:p + blen].decode('utf-8', 'replace')
        else:
            n = struct.unpack_from('<H', self.buf, p)[0]
            p += 2
            if n & 0x8000:
                n = ((n & 0x7FFF) << 16) | struct.unpack_from('<H', self.buf, p)[0]
                p += 2
            s = self.buf[p:p + n * 2].decode('utf-16-le', 'replace')
        self._cache[idx] = s
        return s


class Config:
    __slots__ = ('raw', 'size', 'language', 'country', 'density', 'sdk')

    def __init__(self, buf, off):
        self.size = struct.unpack_from('<I', buf, off)[0]
        self.raw = buf[off:off + self.size]
        lang = self.raw[8:10].decode('latin1')
        ctry = self.raw[10:12].decode('latin1')
        self.language = '' if lang == '\x00\x00' else lang
        self.country = '' if ctry == '\x00\x00' else ctry
        # density field at offset 14, sdkVersion at offset 24 (if present)
        self.density = struct.unpack_from('<H', self.raw, 14)[0] if self.size >= 16 else 0
        self.sdk = struct.unpack_from('<H', self.raw, 24)[0] if self.size >= 26 else 0

    def key(self):
        return bytes(self.raw)

    def is_zh(self):
        return self.language == 'zh'

    def is_default(self):
        return all(b == 0 for b in self.raw[4:])

    def __repr__(self):
        return '<Config %s-%s d=%d sdk=%d>' % (self.language or 'any', self.country or '', self.density, self.sdk)


class Arsc:
    def __init__(self, buf):
        self.buf = buf
        hsz, size, npkg = struct.unpack_from('<HII', buf, 2)
        self.packages = []
        p = hsz
        while p < len(buf) - 8:
            ctype, chsz, csz = struct.unpack_from('<HHI', buf, p)
            if csz < 8:
                break
            if ctype == 0x0200:
                self.packages.append(self._parse_package(p, chsz, csz))
                p += csz
            else:
                p += csz

    def _parse_package(self, off, hsz, csz):
        pkg = {'off': off, 'types': {}, 'type_names': [], 'specs': {}}
        (pid,) = struct.unpack_from('<I', self.buf, off + 8)
        pkg['id'] = pid
        name = self.buf[off + 12:off + 12 + 256].decode('utf-16-le', 'replace').split('\x00')[0]
        pkg['name'] = name
        type_strings_off, last_type, key_strings_off, last_key = struct.unpack_from('<IIII', self.buf, off + 268)
        pkg['type_pool'] = StringPool(self.buf, off + type_strings_off)
        pkg['key_pool'] = StringPool(self.buf, off + key_strings_off)
        p = off + hsz
        while p < off + csz - 8:
            ctype, chsz2, csz2 = struct.unpack_from('<HHI', self.buf, p)
            if csz2 < 8 or p + csz2 > off + csz:
                break
            if ctype == 0x0201:  # type
                self._parse_type(pkg, p, chsz2, csz2)
            elif ctype == 0x0202:  # typeSpec
                tid = self.buf[p + 8]
                pkg['specs'][tid] = p
            p += csz2
        return pkg

    def _parse_type(self, pkg, off, hsz, size):
        tid = self.buf[off + 8]
        entry_count, entries_start = struct.unpack_from('<II', self.buf, off + 12)
        cfg = Config(self.buf, off + 20)
        hdr_cfg_size = cfg.size
        base = off + 20 + hdr_cfg_size
        entries = []
        for i in range(entry_count):
            eo = struct.unpack_from('<I', self.buf, base + i * 4)[0]
            if eo == 0xFFFFFFFF:
                entries.append(None)
                continue
            ep = off + entries_start + eo
            esize, flags, keyidx = struct.unpack_from('<HHI', self.buf, ep)
            entry = {'key': pkg['key_pool'].get(keyidx), 'complex': bool(flags & 1)}
            if entry['complex']:
                entry['parent'] = struct.unpack_from('<I', self.buf, ep + 8)[0]
                (count,) = struct.unpack_from('<I', self.buf, ep + 12)
                entry['map'] = []
                for j in range(count):
                    nm = struct.unpack_from('<I', self.buf, ep + 16 + j * 12)[0]
                    vsize, res0, dtype, data = struct.unpack_from('<HBBI', self.buf, ep + 20 + j * 12)
                    entry['map'].append((nm, dtype, data))
            else:
                vsize, res0, dtype, data = struct.unpack_from('<HBBI', self.buf, ep + esize)
                entry['type'] = dtype
                entry['data'] = data
            entries.append(entry)
        key = (tid, cfg.key())
        pkg['types'][key] = {'config': cfg, 'entries': entries, 'entry_count': entry_count}
        if tid >= len(pkg['type_names']):
            pkg['type_names'].extend(['?'] * (tid + 1 - len(pkg['type_names'])))
        pkg['type_names'][tid] = pkg['type_pool'].get(tid - 1)

    # ---------------- helpers ----------------
    def string(self, data):
        pkg = self.packages[0]
        # global string pool is the first chunk in the file
        return self.global_pool.get(data)

    def __post_init__(self):
        pass

    def collect(self, want_lang=None, want_default=False):
        """Return {(type_name, key_name): value_string} for string-valued entries."""
        out = {}
        for pkg in self.packages:
            for (tid, cfgk), t in pkg['types'].items():
                cfg = t['config']
                if want_default:
                    if not cfg.is_default():
                        continue
                elif want_lang:
                    if cfg.language != want_lang:
                        continue
                    if want_lang == 'zh' and cfg.country not in ('CN', 'TW', 'HK') and cfg.country != '':
                        continue
                tname = pkg['type_names'][tid]
                for e in t['entries']:
                    if not e or e['complex']:
                        continue
                    if e['type'] != 0x03:  # TYPE_STRING
                        continue
                    out[(tname, e['key'])] = self.string(e['data'])
        return out


def load_arsc(path_or_bytes):
    data = path_or_bytes
    if isinstance(path_or_bytes, str):
        data = open(path_or_bytes, 'rb').read()
    a = Arsc(data)
    a.global_pool = StringPool(data, struct.unpack_from('<H', data, 2)[0])
    return a
