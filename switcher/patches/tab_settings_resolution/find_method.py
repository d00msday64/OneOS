"""Find a method's code item in a dex file, including a v041 container (several dex sections in one file).

Usage: find_method.py <classes.dex> <Lclass;> <method name>
Prints, per match: the section's start, the code item's absolute offset, its registers and its instructions (hex).
"""
import struct
import sys


def uleb(d, o):
    r = s = 0
    while True:
        b = d[o]; o += 1
        r |= (b & 0x7f) << s; s += 7
        if b < 0x80:
            return r, o


def sections(d):
    off = 0
    while off < len(d):
        assert d[off:off + 4] == b"dex\n", off
        size = struct.unpack_from("<I", d, off + 32)[0]
        yield off, size
        off += size


def main(path, cls, name):
    d = open(path, "rb").read()
    for base, size in sections(d):
        # v041: the ids' offsets are relative to the container (file) start; try both and keep the one that reads.
        for rel in (0, base):
            try:
                h = lambda o: struct.unpack_from("<I", d, base + o)[0]
                str_n, str_o = h(56), h(60) + rel
                typ_n, typ_o = h(64), h(68) + rel
                met_n, met_o = h(88), h(92) + rel
                cls_n, cls_o = h(96), h(100) + rel

                def string(i):
                    so = struct.unpack_from("<I", d, str_o + 4 * i)[0] + rel
                    _, so = uleb(d, so)
                    e = d.index(b"\0", so)
                    return d[so:e].decode("utf-8", "replace")

                def typ(i):
                    return string(struct.unpack_from("<I", d, typ_o + 4 * i)[0])

                for c in range(cls_n):
                    co = cls_o + 32 * c
                    if typ(struct.unpack_from("<I", d, co)[0]) != cls:
                        continue
                    data = struct.unpack_from("<I", d, co + 24)[0]
                    if not data:
                        continue
                    o = data + rel
                    sf, o = uleb(d, o); inf, o = uleb(d, o); dm, o = uleb(d, o); vm, o = uleb(d, o)
                    for _ in range(sf + inf):
                        _, o = uleb(d, o); _, o = uleb(d, o)
                    for kind, n in (("direct", dm), ("virtual", vm)):
                        idx = 0
                        for _ in range(n):
                            diff, o = uleb(d, o); idx += diff
                            _, o = uleb(d, o); code, o = uleb(d, o)
                            mname = string(struct.unpack_from("<I", d, met_o + 8 * idx + 4)[0])
                            if mname == name and code:
                                co2 = code + rel
                                regs, ins, outs, tries = struct.unpack_from("<HHHH", d, co2)
                                n_ins = struct.unpack_from("<I", d, co2 + 12)[0]
                                insns = d[co2 + 16: co2 + 16 + 2 * n_ins]
                                print("section", base, "rel", rel, kind, "code_off", co2, "regs", regs, "insns", insns.hex(" ", 2))
                    return
            except (IndexError, struct.error, UnicodeDecodeError, ValueError, AssertionError):
                continue


if __name__ == "__main__":
    main(*sys.argv[1:4])
