# repack_jar.py <src.jar> <dst.jar> <dex name> <dex path> [<dex name> <dex path>...]: <src.jar> with those dex files replaced.
import sys, zipfile
src, dst = sys.argv[1:3]
repl = dict(zip(sys.argv[3::2], sys.argv[4::2]))
assert repl and len(sys.argv) % 2 == 1, "usage: repack_jar.py src dst (name path)..."
with zipfile.ZipFile(src) as zi, zipfile.ZipFile(dst, "w") as zo:
    seen = set()
    for info in zi.infolist():
        if info.filename in repl:
            data = open(repl[info.filename], "rb").read(); seen.add(info.filename)
        else:
            data = zi.read(info)
        ni = zipfile.ZipInfo(info.filename, date_time=info.date_time)
        ni.compress_type = info.compress_type; ni.external_attr = info.external_attr
        zo.writestr(ni, data)
    assert seen == set(repl), set(repl) - seen
