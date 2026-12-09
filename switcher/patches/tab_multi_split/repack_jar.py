import sys, zipfile
src, dex_name, dex_path, dst = sys.argv[1:5]
with zipfile.ZipFile(src) as zi, zipfile.ZipFile(dst, "w") as zo:
    n = 0
    for info in zi.infolist():
        data = open(dex_path, "rb").read() if info.filename == dex_name else zi.read(info)
        if info.filename == dex_name: n += 1
        ni = zipfile.ZipInfo(info.filename, date_time=info.date_time)
        ni.compress_type = info.compress_type; ni.external_attr = info.external_attr
        zo.writestr(ni, data)
    assert n == 1, n
