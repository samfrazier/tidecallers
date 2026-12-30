"""Generates the Tide Clock textures, item models and item model definition.

Run from the project root:  python3 tools/gen_tide_clock.py
Each frame is a 16x16 copper porthole; the water inside sits at the tide level for
that point in the cycle (frame 0 = mean level rising, 4 = high, 8 = mean falling, 12 = low).
"""
import json, math, os, struct, zlib

FRAMES = 16
ROOT = "src/main/resources/assets/tidecallers"

def png(path, pixels):
    raw = b"".join(b"\x00" + b"".join(bytes(px) for px in row) for row in pixels)
    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
    data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 16, 16, 8, 6, 0, 0, 0)) \
        + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(data)

def hexc(h, a=255):
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)

OUTLINE   = hexc("4a2616")
RIM_DARK  = hexc("8a4a2a")
RIM       = hexc("c0693d")
RIM_LIGHT = hexc("e8a070")
SKY_TOP   = hexc("cdeeff")
SKY       = hexc("a6dcf7")
FOAM      = hexc("e9f7ff")
SURFACE   = hexc("5aa6f0")
WATER     = hexc("2f6fd6")
DEEP      = hexc("23489c")
MARK      = hexc("f3d2a8")
CLEAR     = (0, 0, 0, 0)

def frame(i):
    phase = i / FRAMES
    level = math.sin(2 * math.pi * phase)      # -1 (low) .. 1 (high)
    waterline = 7.5 - level * 3.0               # pixel row of the surface
    cx = cy = 7.5
    rows = []
    for y in range(16):
        row = []
        for x in range(16):
            dx, dy = x - cx, y - cy
            d = math.hypot(dx, dy)
            if d >= 7.9:
                px = CLEAR
            elif d >= 7.0:
                px = OUTLINE
            elif d >= 5.6:
                # copper rim, lit from the top-left
                light = (-dx - dy) / (d or 1)
                px = RIM_LIGHT if light > 0.55 else RIM_DARK if light < -0.45 else RIM
                # mean-sea-level notches on the left and right of the rim
                if y in (7, 8) and (x <= 1 or x >= 14):
                    px = MARK
            else:
                top = y + 0.5
                if top < waterline - 0.5:
                    px = SKY_TOP if y <= 3 else SKY
                elif top < waterline + 0.5:
                    # surface row, with a little foam where the water meets the glass
                    px = FOAM if abs(dx) >= 4 else SURFACE
                elif top < waterline + 3.5:
                    px = WATER
                else:
                    px = DEEP
            row.append(px)
        rows.append(row)
    return rows

os.makedirs(f"{ROOT}/textures/item", exist_ok=True)
os.makedirs(f"{ROOT}/models/item", exist_ok=True)
os.makedirs(f"{ROOT}/items", exist_ok=True)

for i in range(FRAMES):
    name = f"tide_clock_{i:02d}"
    png(f"{ROOT}/textures/item/{name}.png", frame(i))
    with open(f"{ROOT}/models/item/{name}.json", "w") as f:
        json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": f"tidecallers:item/{name}"}}, f, indent=2)
        f.write("\n")

def model(i):
    return {"type": "minecraft:model", "model": f"tidecallers:item/tide_clock_{i % FRAMES:02d}"}

entries = [{"threshold": 0.0, "model": model(0)}]
entries += [{"threshold": i - 0.5, "model": model(i)} for i in range(1, FRAMES)]
entries.append({"threshold": FRAMES - 0.5, "model": model(0)})

definition = {
    "model": {
        "type": "minecraft:select",
        "property": "minecraft:context_dimension",
        "cases": [{
            "when": "minecraft:overworld",
            "model": {
                "type": "minecraft:range_dispatch",
                "property": "tidecallers:tide_phase",
                "scale": float(FRAMES),
                "entries": entries,
            },
        }],
        # No tides outside the Overworld: show still water at mean level.
        "fallback": model(0),
    }
}
with open(f"{ROOT}/items/tide_clock.json", "w") as f:
    json.dump(definition, f, indent=2)
    f.write("\n")
print(f"wrote {FRAMES} frames")
