"""Looks into a finished APK: would the phone be able to load every native library, and is there anything private inside.

python check-apk.py <apk> [word that must not be there ...]
"""
import struct, sys, zipfile

# What Android itself gives to apps, by the names of the libraries.
SYSTEM = {'libc.so', 'libm.so', 'libdl.so', 'liblog.so', 'libz.so', 'libandroid.so', 'libEGL.so', 'libGLESv2.so', 'libOpenSLES.so', 'libjnigraphics.so', 'libmediandk.so', 'libaaudio.so'}


def read(data):
    """The name of every library an ELF needs, the symbols it gives and the ones it asks for, and its page size."""
    assert data[:4] == b'\x7fELF' and data[4] == 2, 'not a 64-bit ELF'
    programs, size, count = struct.unpack_from('<Q', data, 32)[0], *struct.unpack_from('<HH', data, 54)
    segments = [struct.unpack_from('<IIQQQQQQ', data, programs + i * size) for i in range(count)]
    loads = [s for s in segments if s[0] == 1]
    def place(address): return next(address - s[3] + s[2] for s in loads if s[3] <= address < s[3] + s[5])
    dynamic = next(s for s in segments if s[0] == 2)
    entries = [struct.unpack_from('<qQ', data, dynamic[2] + i * 16) for i in range(dynamic[5] // 16)]
    entries = entries[:next(i for i, e in enumerate(entries) if e[0] == 0)]
    tags = dict(entries)
    strings, symbols = place(tags[5]), place(tags[6])
    def text(at): return data[strings + at:data.index(b'\0', strings + at)].decode()
    needed = [text(value) for tag, value in entries if tag == 1]
    gives, asks, at = set(), set(), symbols + 24
    # The table of strings stands right after the symbols, or the hash tables do: names tell where to stop.
    end = min(place(tags[t]) for t in (5, 4, 0x6ffffef5, 0x6ffffff0) if t in tags and place(tags[t]) > symbols)
    while at + 24 <= end:
        name, info, _, section, _, _ = struct.unpack_from('<IBBHQQ', data, at)
        if name:
            weak = info >> 4 == 2
            if section: gives.add(text(name))
            elif not weak: asks.add(text(name))
        at += 24
    return needed, gives, asks, min(s[7] for s in loads)


bad = []
with zipfile.ZipFile(sys.argv[1]) as apk:
    libs = {name.rsplit('/', 1)[1]: read(apk.read(name)) for name in apk.namelist() if name.startswith('lib/arm64-v8a/')}
    for name, (needed, _, asks, page) in sorted(libs.items()):
        lost = [n for n in needed if n not in libs and n not in SYSTEM]
        if lost: bad.append(f'{name} needs {lost}')
        # What is missing from our own libraries can only be told for the names that Android does not have.
        given = set().union(*(libs[n][1] for n in needed if n in libs)) if needed else set()
        gone = [s for s in asks if s.startswith(('_ZNSt', '_ZNKSt', 'SSL_', 'EVP_', 'BIO_')) and s not in given]
        if gone: bad.append(f'{name} asks for functions nobody has: {gone[:5]}')
        if page < 0x4000: bad.append(f'{name} cannot work with pages of 16 KB')
        print(f'{name}: ok' if not lost and not gone else f'{name}: BAD')
    for name in apk.namelist():
        data = apk.read(name)
        for word in sys.argv[2:]:
            if word.encode() in data: bad.append(f'"{word[:3]}..." is inside {name}')
    total = sum(item.compress_size for item in apk.infolist())
print(f'{total / 1e6:.1f} MB')
if bad: sys.exit('\n'.join(bad))
print('all good')
