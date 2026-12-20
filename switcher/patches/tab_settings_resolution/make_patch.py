"""Byte patch for One UI 9.5's SecSettings.apk on a Galaxy Tab (unofficial, 2026-12-09): no Screen resolution.

One UI 9.5's ScreenResolutionPreferenceController.getAvailabilityStatus returns 5 in DeX and otherwise 0 (AVAILABLE):
the S26 Ultra build folded its multi-resolution check away, so a Galaxy Tab (one panel mode) showed the entry, and
picking a resolution set a density from unset widths (the Tab S8 Ultra came back at 49 dpi). Its last
"const/4 v1, 0" becomes "const/4 v1, 3" (UNSUPPORTED_ON_DEVICE). The dex section's adler32 and SHA-1 and the zip
entry's CRC-32 (local and central headers) follow; the APK signing block is left as it was, as for the Fold8 builds
(system apps are not verified again at boot).

Usage: make_patch.py <SecSettings.apk> <out.txt>
out.txt: "# from <sha256>", "# to <sha256>", then one "<offset> <hex bytes>" line per write, for guest_prepare.sh.
"""
import hashlib
import struct
import sys
import zlib

# One UI 9.5 beta 3 (S948BXXU7ZZLC); beta 2 was 24c88f7d..., its instructions 6200c8435411e703711037140100...
FROM = "9dac1d996527cd60f897425ced141235554224d23b5e961df09f76536b010e95"
# getAvailabilityStatus' instructions (find_method.py): the const/4 v1, 0 is the 13th code unit.
INSNS = bytes.fromhex("6200974454115d04711061140100" "0a01380104001251" "0f0112010f01")


def main(apk_path, out_path):
    apk = bytearray(open(apk_path, "rb").read())
    assert hashlib.sha256(apk).hexdigest() == FROM, "not the One UI 9.5 SecSettings.apk this patch is for"
    # The stored classes.dex entry: its local header, data start and central directory entry.
    lh = 0
    while True:
        assert apk[lh:lh + 4] == b"PK\x03\x04", lh
        method = struct.unpack_from("<H", apk, lh + 8)[0]
        csize, usize = struct.unpack_from("<II", apk, lh + 18)
        nlen, xlen = struct.unpack_from("<HH", apk, lh + 26)
        name = bytes(apk[lh + 30:lh + 30 + nlen])
        data = lh + 30 + nlen + xlen
        if name == b"classes.dex":
            break
        lh = data + csize
    assert method == 0 and csize == usize
    dex = bytearray(apk[data:data + usize])
    at = dex.find(INSNS)
    assert at > 0 and dex.find(INSNS, at + 1) < 0, "getAvailabilityStatus not found once"
    pos = at + 24
    assert dex[pos:pos + 2] == b"\x12\x01"
    dex[pos + 1] = 0x31
    # The v041 section holding it: adler32 from offset 12, SHA-1 from 32, both to the section's end.
    sec = 0
    while True:
        size = struct.unpack_from("<I", dex, sec + 32)[0]
        if sec <= pos < sec + size:
            break
        sec += size
    sig = hashlib.sha1(dex[sec + 32:sec + size]).digest()
    dex[sec + 12:sec + 32] = sig
    ck = zlib.adler32(bytes(dex[sec + 12:sec + size])) & 0xFFFFFFFF
    struct.pack_into("<I", dex, sec + 8, ck)
    crc = zlib.crc32(dex) & 0xFFFFFFFF
    writes = [(data + pos + 1, bytes([0x31])), (data + sec + 8, struct.pack("<I", ck)),
              (data + sec + 12, sig), (lh + 14, struct.pack("<I", crc))]
    # Central directory entry of classes.dex.
    eocd = apk.rindex(b"PK\x05\x06")
    cd = struct.unpack_from("<I", apk, eocd + 16)[0]
    while True:
        assert apk[cd:cd + 4] == b"PK\x01\x02"
        nl, xl, cl = struct.unpack_from("<HHH", apk, cd + 28)
        if bytes(apk[cd + 46:cd + 46 + nl]) == b"classes.dex":
            writes.append((cd + 16, struct.pack("<I", crc)))
            break
        cd += 46 + nl + xl + cl
    for o, b in writes:
        apk[o:o + len(b)] = b
    with open(out_path, "w") as f:
        f.write("# from %s\n# to %s\n" % (FROM, hashlib.sha256(apk).hexdigest()))
        for o, b in writes:
            f.write("%d %s\n" % (o, b.hex()))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
