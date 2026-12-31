"""Generates the mod icon (src/main/resources/assets/tidecallers/icon.png) and a 400px
copy for CurseForge (curseforge/icon.png).

Run from the project root:  python3 tools/gen_icon.py
The art is drawn at 32x32 and scaled up with hard pixel edges.
"""
import math, os, struct, zlib

N = 32

def hexc(h, a=255):
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)

def lerp(a, b, t):
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(4))

SKY_TOP, SKY_LOW = hexc("141b3d"), hexc("2b3f7d")
STAR = hexc("dfe8ff")
MOON, MOON_SHADE, MOON_GLOW = hexc("f6eecb"), hexc("d8cc98"), hexc("3a4f8c")
FOAM, SURFACE, WATER, DEEP, DEEPEST = hexc("e9f7ff"), hexc("5aa6f0"), hexc("2f6fd6"), hexc("23489c"), hexc("172f66")
GLINT = hexc("f6eecb")
POST, POST_LIGHT, POST_DARK, TICK = hexc("c0693d"), hexc("e8a070"), hexc("7a3f22"), hexc("f3d2a8")
CLEAR = (0, 0, 0, 0)

def draw():
    img = [[CLEAR] * N for _ in range(N)]
    # Night sky gradient inside a rounded square.
    for y in range(N):
        for x in range(N):
            r = 5
            cx = min(max(x, r), N - 1 - r)
            cy = min(max(y, r), N - 1 - r)
            if math.hypot(x - cx, y - cy) > r + 0.2:
                continue
            img[y][x] = lerp(SKY_TOP, SKY_LOW, y / (N - 1))
    # Stars.
    for x, y in [(4, 4), (11, 2), (15, 7), (27, 14), (9, 9), (29, 4)]:
        img[y][x] = STAR
    # Full moon with a soft halo, top right.
    mx, my, mr = 22.5, 8.5, 4.6
    for y in range(N):
        for x in range(N):
            d = math.hypot(x - mx, y - my)
            if d < mr:
                img[y][x] = MOON_SHADE if (x - mx) + (y - my) > 2.2 else MOON
            elif d < mr + 1.3 and img[y][x][3]:
                img[y][x] = lerp(img[y][x], MOON_GLOW, 0.6)
    # Sea: a wavy surface with foam on the crests, getting darker with depth.
    for x in range(N):
        crest = 18.5 + 1.4 * math.sin(x * 0.55 + 0.6)
        for y in range(N):
            if not img[y][x][3] or y < crest - 0.5:
                continue
            depth = y - crest
            if depth < 0.5:
                px = FOAM if math.sin(x * 0.55 + 0.6) > 0.55 else SURFACE
            elif depth < 3:
                px = WATER
            elif depth < 7:
                px = DEEP
            else:
                px = DEEPEST
            img[y][x] = px
    # Moonlight glinting on the water below the moon.
    for x, y in [(22, 21), (23, 21), (21, 23), (24, 23), (22, 25), (23, 27)]:
        img[y][x] = GLINT
    # Copper tide gauge standing in the water, with level marks.
    for y in range(7, 29):
        img[y][6] = POST_LIGHT
        img[y][7] = POST
        img[y][8] = POST_DARK
    img[6][7] = POST_LIGHT
    for y in range(9, 28, 3):
        img[y][9] = TICK
    return img

def save(path, img, scale, margin=0):
    """margin is a transparent border in final pixels, to reach sizes that aren't a multiple of 32."""
    size = N * scale + 2 * margin
    def pixel(x, y):
        px, py = (x - margin) // scale, (y - margin) // scale
        return img[py][px] if 0 <= px < N and 0 <= py < N else CLEAR
    rows = []
    for y in range(size):
        rows.append(b"\x00" + b"".join(bytes(pixel(x, y)) for x in range(size)))
    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0))
                + chunk(b"IDAT", zlib.compress(b"".join(rows), 9)) + chunk(b"IEND", b""))

art = draw()
save("src/main/resources/assets/tidecallers/icon.png", art, 4)   # 128x128, shown in Mod Menu
save("curseforge/icon.png", art, 12, margin=8)                   # 400x400, the size CurseForge requires
print("icons written")
