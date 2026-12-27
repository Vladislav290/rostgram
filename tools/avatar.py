"""Draws the sign of the app: python avatar.py <where to put a sheet with all the shapes>. Needs Pillow."""
import sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont, ImageFilter
K = 8
def bez(p0, p1, p2, p3, n=60):
    return [tuple((1-t)**3*a + 3*(1-t)**2*t*b + 3*(1-t)*t*t*c + t**3*d for a, b, c, d in zip(p0, p1, p2, p3)) for t in (i/n for i in range(n+1))]
def leafs(size, mono=False):
    k = size/108
    im = Image.new('RGBA', (size, size)); d = ImageDraw.Draw(im)
    big = bez((54,58),(54,42.4),(62.3,33),(78.5,33)) + bez((78.5,33),(78.5,49.7),(69.6,58),(54,58))
    small = bez((54,66.4),(54,55),(45.7,47.7),(30.6,47.7)) + bez((30.6,47.7),(30.6,60.2),(39.4,66.4),(54,66.4))
    stem = bez((54.4,79),(53.2,70),(53.4,64),(56,56), 160)
    up = 3
    for x, y in stem: d.ellipse([(x-2.5)*k, (y-up-2.5)*k, (x+2.5)*k, (y-up+2.5)*k], fill='#FFFFFF')
    d.polygon([(x*k, (y-up)*k) for x, y in big], fill='#FFFFFF')
    d.polygon([(x*k, (y-up)*k) for x, y in small], fill='#C4F3D8')
    return im
def back(size):
    a, m, b = (47,191,121), (18,138,88), (11,90,74)
    s = Image.new('RGB', (64, 64))
    for y in range(64):
        for x in range(64):
            t = max(0, min(1, ((x/63*108-10)*88 + (y/63*108)*108) / (88*88+108*108)))
            p, q, u = (a, m, t/0.55) if t < 0.55 else (m, b, (t-0.55)/0.45)
            s.putpixel((x, y), tuple(int(i+(j-i)*u) for i, j in zip(p, q)))
    return s.resize((size, size), Image.BICUBIC).convert('RGBA')
def icon(size, shape):
    big = size*4; full = int(big*108/72)
    im = back(full); im.alpha_composite(leafs(full))
    o = (full-big)//2; im = im.crop((o, o, o+big, o+big))
    m = Image.new('L', (big, big)); d = ImageDraw.Draw(m)
    if shape == 'circle': d.ellipse([0,0,big,big], fill=255)
    elif shape == 'leaf':
        d.ellipse([0,0,big,big], fill=255); d.rounded_rectangle([big*0.5,big*0.5,big,big], big*0.16, fill=255, corners=(False, False, True, False))
    else: d.rounded_rectangle([0,0,big,big], big*0.27, fill=255)
    im.putalpha(m); return im.resize((size, size), Image.LANCZOS)
out = str(Path(__file__).parent.parent / 'docs')
icon(512, 'leaf').save(out + '/avatar.png')
full = back(1024); full.alpha_composite(leafs(1024).resize((1360,1360), Image.LANCZOS).crop((168,168,1192,1192))); full.convert('RGB').save(out + '/avatar-square.png')
sheet = Image.new('RGBA', (1300, 420), '#EAF3EC'); x = 40
for shape, size in (('leaf', 300), ('square', 300), ('circle', 300), ('square', 120), ('circle', 64)):
    sheet.alpha_composite(icon(size, shape), (x, 60 + (300-size)//2)); x += size + 32
sheet.convert('RGB').save(sys.argv[1])