"""Minimal read-only ELF helpers: DT_NEEDED, soname, exported symbols, machine/class."""
import struct


def parse(data):
    assert data[:4] == b'\x7fELF', 'not ELF'
    cls = data[4]                     # 1 = 32-bit, 2 = 64-bit
    machine = struct.unpack_from('<H', data, 18)[0]
    is64 = cls == 2
    if is64:
        e_shoff = struct.unpack_from('<Q', data, 0x28)[0]
        e_shentsize = struct.unpack_from('<H', data, 0x3a)[0]
        e_shnum = struct.unpack_from('<H', data, 0x3c)[0]
        e_phoff = struct.unpack_from('<Q', data, 0x20)[0]
        e_phentsize = struct.unpack_from('<H', data, 0x36)[0]
        e_phnum = struct.unpack_from('<H', data, 0x38)[0]
    else:
        e_shoff = struct.unpack_from('<I', data, 0x20)[0]
        e_shentsize = struct.unpack_from('<H', data, 0x2e)[0]
        e_shnum = struct.unpack_from('<H', data, 0x30)[0]
        e_phoff = struct.unpack_from('<I', data, 0x1c)[0]
        e_phentsize = struct.unpack_from('<H', data, 0x2a)[0]
        e_phnum = struct.unpack_from('<H', data, 0x2c)[0]

    secs = []
    for i in range(e_shnum):
        o = e_shoff + i * e_shentsize
        if is64:
            name, typ, flags, addr, off, size, link, info, align, entsize = struct.unpack_from('<IIQQQQIIQQ', data, o)
        else:
            name, typ, flags, addr, off, size, link, info, align, entsize = struct.unpack_from('<IIIIIIIIII', data, o)
        secs.append(dict(name=name, type=typ, addr=addr, off=off, size=size,
                         link=link, entsize=entsize))

    # section header string table
    shstr = b''
    if e_shnum and secs[0]['type'] == 0:
        shstr = data[secs[0]['off']:secs[0]['off'] + secs[0]['size']]

    def secname(off):
        if not shstr or off >= len(shstr):
            return ''
        end = shstr.find(b'\0', off)
        return shstr[off:end].decode('utf-8', 'replace')

    for s in secs:
        s['sname'] = secname(s['name'])

    dyn = next((s for s in secs if s['type'] == 6), None)   # SHT_DYNAMIC
    dynstr = b''
    needed, soname, rpath = [], '', ''
    if dyn:
        strtab = secs[dyn['link']]
        dynstr = data[strtab['off']:strtab['off'] + strtab['size']]
        step = 16 if is64 else 8
        fmt = '<qQ' if is64 else '<iI'
        for j in range(dyn['size'] // step):
            tag, val = struct.unpack_from(fmt, data, dyn['off'] + j * step)
            if tag == 0:
                break
            if tag == 1:
                needed.append(_str(dynstr, val))
            elif tag == 14:
                soname = _str(dynstr, val)
            elif tag == 15:
                rpath = _str(dynstr, val)

    syms = []
    dynsym = next((s for s in secs if s['type'] == 11), None)   # SHT_DYNSYM
    if dynsym and dynstr:
        cnt = dynsym['size'] // (24 if is64 else 16)
        for j in range(cnt):
            o = dynsym['off'] + j * (24 if is64 else 16)
            if is64:
                st_name, st_info, st_other, st_shndx, st_value, st_size = struct.unpack_from('<IBBHQQ', data, o)
            else:
                st_name, st_value, st_size, st_info, st_other, st_shndx = struct.unpack_from('<IIIBBH', data, o)
            nm = _str(dynstr, st_name)
            if nm:
                syms.append((nm, st_value, st_size, st_info >> 4, st_info & 0xf))

    return dict(cls=cls, is64=is64, machine=machine, needed=needed, soname=soname,
                rpath=rpath, symbols=syms, sections=secs, size=len(data))


def _str(tab, off):
    if off >= len(tab):
        return ''
    end = tab.find(b'\0', off)
    return tab[off:end].decode('utf-8', 'replace')
