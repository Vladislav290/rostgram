"""Takes one file out of the NDK on Google's server without downloading all of it.

python ndk-file.py <version, such as 30.0.16248370> <end of the path inside> <where to put it>
"""
import io, re, sys, urllib.request, zipfile

BASE = 'https://dl.google.com/android/repository/'
version, wanted, target = sys.argv[1:4]


class Remote(io.RawIOBase):
    """A file on a server that is read in parts."""

    def __init__(self, url):
        self.url, self.at, self.parts = url, 0, {}
        with urllib.request.urlopen(urllib.request.Request(url, method='HEAD'), timeout=30) as answer:
            self.size = int(answer.headers['Content-Length'])

    def seekable(self): return True
    def readable(self): return True
    def tell(self): return self.at

    def seek(self, offset, whence=0):
        self.at = offset + (0 if whence == 0 else self.at if whence == 1 else self.size)
        return self.at

    def part(self, number, step=1 << 20):
        if number not in self.parts:
            ask = urllib.request.Request(self.url, headers={'Range': f'bytes={number * step}-{min((number + 1) * step, self.size) - 1}'})
            with urllib.request.urlopen(ask, timeout=60) as answer:
                assert answer.status == 206, 'the server does not give parts'
                self.parts[number] = answer.read()
        return self.parts[number]

    def readinto(self, buffer):
        if self.at >= self.size: return 0
        number, start = divmod(self.at, 1 << 20)
        data = self.part(number)[start:start + len(buffer)]
        buffer[:len(data)] = data
        self.at += len(data)
        return len(data)


listing = urllib.request.urlopen(BASE + 'repository2-3.xml', timeout=60).read().decode()
package = re.search(r'<remotePackage path="ndk;' + re.escape(version) + r'">.*?</remotePackage>', listing, re.S).group(0)
name = re.search(r'<url>([^<]*linux[^<]*)</url>', package).group(1)
with zipfile.ZipFile(io.BufferedReader(Remote(BASE + name), 1 << 16)) as archive:
    found = [item for item in archive.namelist() if item.endswith(wanted)]
    assert len(found) == 1, found
    with open(target, 'wb') as out:
        out.write(archive.read(found[0]))  # The archive has a checksum of every file, zipfile compares it.
print('took', found[0], 'from', name)
