"""Makes the numbers for the test of the cipher without any code of the app: python vectors.py <java.exe>"""
import hashlib, hmac, pathlib, subprocess, sys

here = pathlib.Path(__file__).parent
folder = here.parent.parent / 'rust' / 'tests'
folder.mkdir(exist_ok=True)
key = hashlib.scrypt(b'correct horse', salt=b'veilgram-chat-v1:u:1:2', n=1 << 16, r=8, p=1, maxmem=128 << 20, dklen=32)
mark = hmac.new(key, b'fingerprint', hashlib.sha256).hexdigest().upper()
(folder / 'key.txt').write_text(key.hex())
(folder / 'fingerprint.txt').write_text(' '.join(mark[i:i + 4] for i in range(0, 16, 4)))
subprocess.run([sys.argv[1], '-Dfile.encoding=UTF-8', str(here / 'Vectors.java'), str(folder)], check=True)
print('made', *(file.name for file in folder.iterdir()))
