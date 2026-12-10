#!/usr/bin/env python3
"""Builds the Zombies gun models: Java item models (open them in Blockbench) with hand-painted atlases.

Each gun is a list of parts in Minecraft's 16-unit model grid, barrel pointing north (-z). Every face of every
part gets its own patch in the gun's atlas, painted for its material at 4 pixels per unit, so a 2x8 side becomes
8x32 pixels of brushed metal, wood grain or knurling. Run from the repo root: python3 tools/weapons/generate.py
"""
import json
import math
import os
import random
import struct
import zlib

ROOT = os.path.join(os.path.dirname(__file__), "..", "..", "src", "main", "resources", "assets", "rainsstreamkit")
PX = 4  # texture pixels per model unit
WIDTH = 128  # atlas width; height grows to the next power of two

# Material: (base colour, painter)
def rgb(h):
    return ((h >> 16) & 255, (h >> 8) & 255, h & 255)


def clamp(v):
    return max(0, min(255, int(v)))


def shade(c, f):
    return tuple(clamp(x * f) for x in c)


def mix(a, b, t):
    return tuple(clamp(a[i] + (b[i] - a[i]) * t) for i in range(3))


def bevel(img, w, h, light=1.18, dark=0.72):
    for x in range(w):
        img[0][x] = shade(img[0][x], light)
        img[h - 1][x] = shade(img[h - 1][x], dark)
    for y in range(h):
        img[y][0] = shade(img[y][0], light * 0.97)
        img[y][w - 1] = shade(img[y][w - 1], dark * 1.05)


def paint_metal(base, w, h, rnd, scratches=True):
    img = [[shade(base, 0.94 + 0.12 * rnd.random()) for _ in range(w)] for _ in range(h)]
    # brushed: long faint streaks along the wider side
    for y in range(h):
        f = 0.96 + 0.08 * rnd.random()
        for x in range(w):
            img[y][x] = shade(img[y][x], f)
    if scratches and w * h > 24:
        for _ in range(max(1, w * h // 90)):
            y, x0 = rnd.randrange(h), rnd.randrange(w)
            for x in range(x0, min(w, x0 + rnd.randint(2, 5))):
                img[y][x] = shade(img[y][x], 1.25)
    bevel(img, w, h)
    return img


def paint_paint(base, w, h, rnd):
    img = [[shade(base, 0.97 + 0.05 * rnd.random()) for _ in range(w)] for _ in range(h)]
    for y in range(h):
        for x in range(w):
            img[y][x] = shade(img[y][x], 1.08 - 0.16 * y / max(1, h - 1))
    bevel(img, w, h, 1.15, 0.78)
    return img


def paint_wood(base, w, h, rnd):
    along_x = w >= h
    img = [[base] * w for _ in range(h)]
    phase = rnd.random() * 6
    for y in range(h):
        for x in range(w):
            a, b = (y, x) if along_x else (x, y)
            g = math.sin(a * 1.7 + math.sin(b * 0.35 + phase) * 1.4)
            f = 0.86 + 0.1 * g + 0.06 * rnd.random()
            img[y][x] = shade(base, f)
    for _ in range(max(1, w * h // 70)):
        x, y = rnd.randrange(w), rnd.randrange(h)
        img[y][x] = shade(base, 0.62)
    bevel(img, w, h, 1.12, 0.7)
    return img


def paint_grip(base, w, h, rnd):
    img = [[base] * w for _ in range(h)]
    for y in range(h):
        for x in range(w):
            img[y][x] = shade(base, 1.18 if (x + y) % 3 == 0 else (0.78 if (x - y) % 3 == 0 else 0.95))
    bevel(img, w, h, 1.1, 0.65)
    return img


def paint_glow(base, w, h, rnd):
    img = [[base] * w for _ in range(h)]
    cx, cy = (w - 1) / 2, (h - 1) / 2
    for y in range(h):
        for x in range(w):
            d = math.hypot((x - cx) / max(1, w / 2), (y - cy) / max(1, h / 2))
            img[y][x] = mix(base, (255, 255, 255), max(0.0, 0.55 - d * 0.5) + 0.08 * rnd.random())
    return img


def paint_lens(base, w, h, rnd):
    img = [[mix(base, (10, 20, 30), y / max(1, h - 1) * 0.6) for x in range(w)] for y in range(h)]
    if w > 2 and h > 2:
        img[1][1] = (230, 250, 255)
        if w > 3:
            img[1][2] = (180, 220, 240)
    return img


def paint_rubber(base, w, h, rnd):
    img = [[shade(base, 0.9 + 0.15 * rnd.random()) for _ in range(w)] for _ in range(h)]
    bevel(img, w, h, 1.08, 0.8)
    return img


def paint_vents(base, w, h, rnd):
    img = paint_metal(base, w, h, rnd, scratches=False)
    for y in range(h):
        for x in range(w):
            if (x if w >= h else y) % 3 == 1 and 0 < y < h - 1 and 0 < x < w - 1:
                img[y][x] = shade(base, 0.35)
    return img


def paint_prismarine(base, w, h, rnd):
    img = [[mix(base, (40, 110, 100), rnd.random() * 0.5) for _ in range(w)] for _ in range(h)]
    for _ in range(max(1, w * h // 20)):
        x, y = rnd.randrange(w), rnd.randrange(h)
        img[y][x] = mix(base, (150, 220, 200), 0.6)
    bevel(img, w, h, 1.12, 0.7)
    return img


def paint_bamboo(base, w, h, rnd):
    along_x = w >= h
    img = [[base] * w for _ in range(h)]
    for y in range(h):
        for x in range(w):
            a = x if along_x else y
            b = y if along_x else x
            f = 0.92 + 0.08 * rnd.random() + (0.12 if b == 0 else 0)
            if a % 14 in (0, 1):
                f *= 0.7
            img[y][x] = shade(base, f)
    bevel(img, w, h, 1.1, 0.75)
    return img


def paint_gold(base, w, h, rnd):
    img = paint_paint(base, w, h, rnd)
    for _ in range(max(1, w * h // 40)):
        x, y = rnd.randrange(w), rnd.randrange(h)
        img[y][x] = (255, 250, 200)
    return img


def paint_brass(base, w, h, rnd):
    img = [[shade(base, 0.97 + 0.05 * rnd.random()) for _ in range(w)] for _ in range(h)]
    # a polished band catches the light along the case
    for y in range(h):
        for x in range(w):
            t = (x if w >= h else y) / max(1, (w if w >= h else h) - 1)
            img[y][x] = shade(img[y][x], 1.0 + 0.18 * math.exp(-((t - 0.35) ** 2) / 0.02))
    return img


def paint_primer(base, w, h, rnd):
    img = [[shade(base, 0.95 + 0.1 * rnd.random()) for _ in range(w)] for _ in range(h)]
    cx, cy, r = (w - 1) / 2, (h - 1) / 2, min(w, h) / 2
    for y in range(h):
        for x in range(w):
            d = math.hypot(x - cx, y - cy) / r
            if d < 0.45:
                img[y][x] = shade(rgb(0xB87333), 1.05 - 0.2 * d)
            elif d < 0.6:
                img[y][x] = shade(base, 0.55)
    return img


def paint_hull(base, w, h, rnd):
    img = paint_paint(base, w, h, rnd)
    # faint ribs along a plastic shotgun hull
    along_x = w >= h
    for y in range(h):
        for x in range(w):
            a = y if along_x else x
            if a % 3 == 0:
                img[y][x] = shade(img[y][x], 0.9)
    return img


def paint_crimp(base, w, h, rnd):
    img = [[shade(base, 0.8) for _ in range(w)] for _ in range(h)]
    cx, cy = (w - 1) / 2, (h - 1) / 2
    for y in range(h):
        for x in range(w):
            ang = math.atan2(y - cy, x - cx)
            if math.cos(ang * 6) > 0.6:
                img[y][x] = shade(base, 0.55)
    img[int(cy)][int(cx)] = shade(base, 0.4)
    return img


PAINTERS = {
    "brass": paint_brass, "primer": paint_primer, "hull": paint_hull, "crimp": paint_crimp,
    "metal": paint_metal, "paint": paint_paint, "wood": paint_wood, "grip": paint_grip, "glow": paint_glow,
    "lens": paint_lens, "rubber": paint_rubber, "vents": paint_vents, "prismarine": paint_prismarine,
    "bamboo": paint_bamboo, "gold": paint_gold,
}


class Gun:
    def __init__(self, name, title):
        self.name, self.title, self.parts = name, title, []
        self.port = None  # where spent cases leave the gun, in model units


    def box(self, frm, to, material, colour, rot=None, glow=False, name=None):
        self.parts.append(dict(frm=frm, to=to, material=material, colour=rgb(colour), rot=rot, glow=glow,
                               name=name or f"{material}_{len(self.parts)}"))
        return self

    def anchor(self):
        """Moves the gun so its grip sits where the hand holds an item; the display transforms then fit every gun."""
        grip = next((p for p in self.parts if p["name"] == "grip"), None)
        if grip is None:
            return
        dy = GRIP[0] - grip["to"][1]
        dz = GRIP[1] - (grip["frm"][2] + grip["to"][2]) / 2
        if self.port:
            self.port = (self.port[0], self.port[1] + dy, self.port[2] + dz)
        for p in self.parts:
            p["frm"] = (p["frm"][0], p["frm"][1] + dy, p["frm"][2] + dz)
            p["to"] = (p["to"][0], p["to"][1] + dy, p["to"][2] + dz)
            if p["rot"]:
                axis, angle, (ox, oy, oz) = p["rot"]
                p["rot"] = (axis, angle, (ox, oy + dy, oz + dz))

    def display(self):
        lo = [min(p["frm"][i] for p in self.parts) for i in range(3)]
        hi = [max(p["to"][i] for p in self.parts) for i in range(3)]
        size = max(hi[2] - lo[2], hi[1] - lo[1])
        scale = round(min(1.0, 15 / size), 3)
        cy, cz = (lo[1] + hi[1]) / 2 - 8, (lo[2] + hi[2]) / 2 - 8
        d = json.loads(json.dumps(DISPLAY))
        if hi[2] - lo[2] > 20:
            # long guns hang their stock past the camera; lift them and push them out so scope and muzzle show
            for hand, x in (("firstperson_righthand", 3), ("firstperson_lefthand", -3)):
                d[hand]["translation"] = [x, 3.5, -4]
        d["gui"] = {"rotation": [0, -90, 0], "translation": [round(-cz * scale, 2), round(-cy * scale, 2), 0],
                    "scale": [scale] * 3}
        return d

    def build(self):
        self.anchor()
        rnd = random.Random(self.name)
        patches, elements = [], []
        shelf_x = shelf_y = shelf_h = 0
        for p in self.parts:
            (x1, y1, z1), (x2, y2, z2) = p["frm"], p["to"]
            dx, dy, dz = x2 - x1, y2 - y1, z2 - z1
            sizes = {"north": (dx, dy), "south": (dx, dy), "east": (dz, dy), "west": (dz, dy), "up": (dx, dz), "down": (dx, dz)}
            faces = {}
            for face, (fw, fh) in sizes.items():
                w, h = max(1, round(fw * PX)), max(1, round(fh * PX))
                if shelf_x + w > WIDTH:
                    shelf_x, shelf_y, shelf_h = 0, shelf_y + shelf_h, 0
                col = shade(p["colour"], 0.8) if face == "down" else p["colour"]
                patches.append((shelf_x, shelf_y, PAINTERS[p["material"]](col, w, h, rnd)))
                faces[face] = [shelf_x, shelf_y, shelf_x + w, shelf_y + h]
                shelf_x += w
                shelf_h = max(shelf_h, h)
            e = {"name": p["name"], "from": list(p["frm"]), "to": list(p["to"]), "faces": faces}
            if p["rot"]:
                axis, angle, origin = p["rot"]
                e["rotation"] = {"angle": angle, "axis": axis, "origin": list(origin)}
            if p["glow"]:
                e["light_emission"] = 15
            elements.append(e)
        height = 16
        while height < shelf_y + shelf_h:
            height *= 2
        rows = [[(0, 0, 0, 0)] * WIDTH for _ in range(height)]
        for x0, y0, img in patches:
            for y, row in enumerate(img):
                for x, c in enumerate(row):
                    rows[y0 + y][x0 + x] = c + (255,)
        for e in elements:
            e["faces"] = {f: {"uv": [round(a * 16 / WIDTH, 4), round(b * 16 / height, 4), round(c * 16 / WIDTH, 4),
                                     round(d * 16 / height, 4)], "texture": "#0"} for f, (a, b, c, d) in e["faces"].items()}
        tex = f"rainsstreamkit:item/zombies/{self.name}"
        model = {"credit": "Rain's Hypixel Stream Kit", "texture_size": [WIDTH, height],
                 "textures": {"0": tex, "particle": tex}, "elements": elements, "display": self.display(), "gui_light": "front"}
        return model, rows, height


GRIP = (8.2, 10)  # grip top (y) and centre (z) of the pistol, whose transforms were tuned first

DISPLAY = {
    "firstperson_righthand": {"rotation": [0, 0, 0], "translation": [3, 2, -2], "scale": [0.7, 0.7, 0.7]},
    "firstperson_lefthand": {"rotation": [0, 0, 0], "translation": [-3, 2, -2], "scale": [0.7, 0.7, 0.7]},
    # the hand layer lays the item's -z along the arm and players aim guns in the bow pose, which turns the arm
    # 0.1 rad inwards; -6 on y points the barrel back along the line of sight
    "thirdperson_righthand": {"rotation": [0, -6, 0], "translation": [0, 0, -2], "scale": [0.75, 0.75, 0.75]},
    "thirdperson_lefthand": {"rotation": [0, 6, 0], "translation": [0, 0, -2], "scale": [0.75, 0.75, 0.75]},
    "gui": {"rotation": [20, -90, 0], "translation": [0, -1, 0], "scale": [0.72, 0.72, 0.72]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
    "fixed": {"rotation": [0, -90, 0], "translation": [0, 0, 0], "scale": [0.8, 0.8, 0.8]},
    "head": {"rotation": [0, 0, 0], "translation": [0, 13, 7], "scale": [0.8, 0.8, 0.8]},
}

STEEL, DARK, BLACK, LIGHT = 0x8C9196, 0x3B3F44, 0x1E2023, 0xC8CDD2
WALNUT, OAK, GRIPC = 0x6B4226, 0x9A6B3F, 0x2A2A2D
SLIDE, POLY, HOOD = 0x383B40, 0x2C2E32, 0x7D8389


SLIDE_PARTS = {"slide", "slide top front", "slide top rear", "serrations", "front sight", "front dot",
               "rear sight left", "rear sight right", "rear dot left", "rear dot right"}


def pistol():
    """A polymer police service pistol: squared black slide, polymer frame with an accessory rail, stippled grip."""
    g = Gun("pistol", "Pistol")
    grip = ("x", -22.5, (8, 8, 10))
    g.box((7.2, 9.6, 1.8), (8.8, 11.3, 11), "metal", SLIDE, name="slide")
    g.box((7.35, 11.3, 1.9), (8.65, 11.6, 4.6), "metal", SLIDE, name="slide top front")
    g.box((7.45, 11.3, 4.6), (8.55, 11.62, 7.2), "metal", HOOD, name="barrel hood")
    g.box((7.35, 11.3, 7.2), (8.65, 11.6, 10.9), "metal", SLIDE, name="slide top rear")
    g.box((8.8, 10.35, 4.6), (8.86, 11.3, 7.2), "metal", HOOD, name="ejection port")
    g.box((7.14, 9.8, 9.1), (8.86, 11.1, 10.8), "vents", SLIDE, name="serrations")
    g.box((7.6, 10.05, 1.68), (8.4, 10.85, 1.8), "metal", HOOD, name="muzzle")
    g.box((7.8, 10.25, 1.63), (8.2, 10.65, 1.68), "metal", BLACK, name="bore")
    g.box((7.8, 11.6, 2.2), (8.2, 12, 2.7), "metal", BLACK, name="front sight")
    g.box((7.93, 11.74, 2.7), (8.07, 11.88, 2.72), "paint", 0xF2F2F2, name="front dot")
    g.box((7.3, 11.6, 10.2), (7.8, 12.05, 10.7), "metal", BLACK, name="rear sight left")
    g.box((8.2, 11.6, 10.2), (8.7, 12.05, 10.7), "metal", BLACK, name="rear sight right")
    g.box((7.5, 11.72, 10.7), (7.64, 11.86, 10.72), "paint", 0xF2F2F2, name="rear dot left")
    g.box((8.36, 11.72, 10.7), (8.5, 11.86, 10.72), "paint", 0xF2F2F2, name="rear dot right")
    g.box((7.15, 9.3, 6.6), (7.2, 9.6, 7.8), "metal", BLACK, name="slide stop")
    g.box((7.3, 8.6, 2.2), (8.7, 9.6, 10.9), "paint", POLY, name="frame")
    g.box((7.35, 8.2, 2.2), (8.65, 8.6, 5.6), "vents", POLY, name="rail")
    g.box((7.3, 8.9, 10.9), (8.7, 9.5, 11.5), "paint", POLY, name="beavertail")
    g.box((7.45, 7.0, 5.6), (8.55, 8.6, 6.0), "paint", POLY, name="guard front")
    g.box((7.45, 6.8, 5.6), (8.55, 7.2, 8.4), "paint", POLY, name="guard bottom")
    g.box((7.85, 7.4, 6.9), (8.15, 8.6, 7.3), "metal", BLACK, name="trigger")
    g.box((7.95, 7.6, 6.85), (8.05, 8.2, 6.9), "metal", HOOD, name="trigger safety")
    g.box((7.25, 4.2, 8.6), (8.75, 8.6, 10.9), "grip", POLY, rot=grip, name="grip")
    for y in (7.4, 6.3, 5.2):
        g.box((7.3, y, 8.4), (8.7, y + 0.5, 8.6), "paint", POLY, rot=grip, name=f"finger groove {y}")
    g.box((7.2, 3.8, 8.5), (8.8, 4.2, 11.0), "paint", BLACK, rot=grip, name="magazine base")
    g.port = (9.1, 11.0, 5.9)
    return g


def guard(g, z, length=2.2, colour=BLACK, y=7.6, top=8.6):
    """A trigger guard loop and its trigger, hanging from the receiver's underside at y=top."""
    g.box((7.6, y, z), (8.4, y + 0.25, z + length), "metal", colour, name="trigger guard")
    g.box((7.6, y, z), (8.4, top, z + 0.25), "metal", colour, name="guard front")
    g.box((7.85, y + 0.3, z + 0.9), (8.15, top, z + 1.2), "metal", colour, name="trigger")


def stock(g, z, wood, material="wood", top=11.0, toe=7.0, end=18.6, pad=BLACK, pad_material="rubber"):
    """A stepped butt stock: comb level with the receiver, a wrist behind the grip, the toe dropping to the butt."""
    g.box((7.3, 9.2, z), (8.7, top, end), material, wood, name="stock comb")
    g.box((7.3, 8.2, z + 0.8), (8.7, 9.2, z + 2.8), material, wood, name="stock wrist")
    g.box((7.3, toe, z + 2.8), (8.7, 9.2, end), material, wood, name="stock toe")
    g.box((7.2, toe - 0.1, end), (8.8, top + 0.1, end + 0.45), pad_material, pad, name="butt pad")


def rifle():
    # a Kalashnikov: slant brake, gas tube over the barrel, two-piece wooden handguard, curved steel magazine
    wood, dwood = 0x8B4A26, 0x6E3A1E
    g = Gun("rifle", "Rifle")
    g.box((7.65, 9.8, -6), (8.35, 10.5, 1.5), "metal", BLACK, name="barrel")
    g.box((7.55, 9.7, -6.8), (8.45, 10.6, -6), "vents", DARK, name="muzzle brake")
    g.box((7.6, 9.7, -5.2), (8.4, 11.3, -4.6), "metal", BLACK, name="front sight block")
    g.box((7.85, 11.3, -5.1), (8.15, 11.8, -4.8), "metal", BLACK, name="front sight post")
    g.box((7.9, 9.45, -4.6), (8.1, 9.7, 1.5), "metal", STEEL, name="cleaning rod")
    g.box((7.5, 9.6, -1.2), (8.5, 11.3, -0.4), "metal", BLACK, name="gas block")
    g.box((7.6, 10.6, -0.4), (8.4, 11.2, 2.6), "metal", DARK, name="gas tube")
    g.box((7.15, 8.7, 1.2), (8.85, 10.6, 1.5), "metal", DARK, name="handguard cap")
    g.box((7.2, 8.8, 1.5), (8.8, 10.5, 6.2), "wood", wood, name="lower handguard")
    g.box((7.35, 10.5, 2.6), (8.65, 11.3, 6.2), "wood", dwood, name="upper handguard")
    g.box((7.15, 8.6, 6.2), (8.85, 11.1, 12.2), "metal", DARK, name="receiver")
    g.box((7.25, 11.1, 6.4), (8.75, 11.5, 12.2), "metal", DARK, name="dust cover")
    g.box((7.45, 11.5, 7.0), (8.55, 11.65, 12.0), "vents", DARK, name="dust cover ribs")
    g.box((7.5, 11.1, 6.2), (8.5, 11.8, 7.0), "metal", BLACK, name="rear sight")
    g.box((8.85, 10.2, 7.4), (8.9, 10.9, 10.2), "metal", STEEL, name="ejection port")
    g.box((8.9, 10.3, 7.5), (9.4, 10.7, 8.0), "metal", STEEL, name="charging handle")
    g.box((8.85, 9.5, 8.8), (8.95, 9.9, 11.8), "metal", BLACK, name="safety lever")
    curve = ("x", 22.5, (8, 7.7, 8.4))
    g.box((7.2, 7.6, 7.0), (8.8, 8.6, 8.6), "metal", BLACK, name="magazine")
    g.box((7.2, 5.4, 6.8), (8.8, 7.7, 8.4), "vents", BLACK, rot=curve, name="magazine curve")
    g.box((7.15, 5.1, 6.6), (8.85, 5.5, 8.6), "metal", DARK, rot=curve, name="magazine base")
    guard(g, 9.0)
    g.box((7.3, 5.6, 11.0), (8.7, 8.6, 12.4), "grip", 0x4A2A18, rot=("x", -22.5, (8, 8.6, 11.7)), name="grip")
    g.box((7.3, 8.4, 12.2), (8.7, 10.9, 14.4), "wood", wood, name="stock wrist")
    g.box((7.25, 7.2, 14.4), (8.75, 10.7, 18.4), "wood", wood, name="stock")
    g.box((7.2, 7.1, 18.4), (8.8, 10.8, 18.8), "metal", DARK, name="butt plate")
    g.port = (9.15, 10.55, 8.8)
    return g


PUMP_PARTS = {"pump", "action bar"} | {f"pump groove {z}" for z in (0.8, 1.8, 2.8, 3.8)}
MOVING = {"pistol": (SLIDE_PARTS, "slide"), "shotgun": (PUMP_PARTS, "pump")}


def shotgun():
    # a pump action: vent rib with a bead, magazine tube under the barrel held by a clamp, grooved wooden pump
    wood, groove = 0x6A4428, 0x4E3220
    g = Gun("shotgun", "Shotgun")
    g.box((7.5, 10.2, -6), (8.5, 11.2, 7.2), "metal", DARK, name="barrel")
    g.box((7.75, 11.2, -6), (8.25, 11.45, 7.2), "vents", BLACK, name="vent rib")
    g.box((7.85, 11.45, -5.8), (8.15, 11.75, -5.5), "metal", LIGHT, name="bead")
    g.box((7.65, 10.4, -6.08), (8.35, 11.0, -6), "metal", BLACK, name="bore")
    g.box((7.55, 9.2, -3.6), (8.45, 10.2, 7.2), "metal", STEEL, name="magazine tube")
    g.box((7.45, 9.1, -4.1), (8.55, 10.3, -3.6), "metal", DARK, name="magazine cap")
    g.box((7.4, 9.0, -3.2), (8.6, 11.3, -2.8), "metal", BLACK, name="barrel clamp")
    g.box((7.2, 8.6, 0), (8.8, 10.5, 5), "wood", wood, name="pump")
    for z in (0.8, 1.8, 2.8, 3.8):
        g.box((7.15, 9.0, z), (8.85, 10.1, z + 0.4), "wood", groove, name=f"pump groove {z}")
    g.box((7.6, 8.9, 5), (8.4, 9.3, 7.2), "metal", STEEL, name="action bar")
    g.box((7.15, 8.6, 7.2), (8.85, 11.3, 12.2), "metal", BLACK, name="receiver")
    g.box((8.85, 9.8, 8.2), (8.9, 10.9, 11), "metal", STEEL, name="ejection port")
    g.box((7.3, 8.35, 8.6), (8.7, 8.6, 10.0), "metal", STEEL, name="loading port")
    guard(g, 10.0, colour=BLACK, y=7.6, top=8.35)
    g.box((7.3, 5.8, 11.6), (8.7, 8.6, 13.0), "wood", wood, rot=("x", -22.5, (8, 8.6, 12.3)), name="grip")
    stock(g, 12.2, wood)
    g.port = (9.15, 10.35, 9.6)
    return g


def double_barrel():
    # a side-by-side: case-hardened action, top lever, two hammers and two triggers, splinter forend
    case = 0xA7A9A0
    g = Gun("double_barrel", "Double Barrel Shotgun")
    g.box((6.7, 10, -6), (7.95, 11.25, 8.6), "metal", DARK, name="left barrel")
    g.box((8.05, 10, -6), (9.3, 11.25, 8.6), "metal", DARK, name="right barrel")
    g.box((6.95, 10.25, -6.08), (7.7, 11.0, -6), "metal", BLACK, name="left bore")
    g.box((8.3, 10.25, -6.08), (9.05, 11.0, -6), "metal", BLACK, name="right bore")
    g.box((7.9, 10.9, -6), (8.1, 11.4, 8.6), "metal", LIGHT, name="rib")
    g.box((7.9, 11.4, -5.8), (8.1, 11.65, -5.5), "metal", LIGHT, name="bead")
    g.box((7.2, 9.6, -6), (8.8, 10.1, 8.6), "metal", BLACK, name="under rib")
    g.box((7.0, 8.9, 2), (9.0, 10.0, 8.6), "wood", WALNUT, name="forend")
    g.box((7.1, 9.0, 1.6), (8.9, 9.9, 2.0), "metal", case, name="forend tip")
    g.box((6.75, 8.6, 8.6), (9.25, 11.4, 11.6), "metal", case, name="action")
    g.box((6.7, 9.0, 8.9), (9.3, 10.9, 11.3), "vents", 0x8A8C84, name="engraving")
    g.box((7.7, 11.4, 10.8), (8.3, 11.7, 12.4), "metal", STEEL, name="top lever")
    g.box((7.0, 11.4, 10.9), (7.6, 12.2, 11.6), "metal", BLACK, name="left hammer")
    g.box((8.4, 11.4, 10.9), (9.0, 12.2, 11.6), "metal", BLACK, name="right hammer")
    g.box((7.6, 7.6, 10.0), (8.4, 7.85, 12.2), "metal", case, name="trigger guard")
    g.box((7.6, 7.6, 10.0), (8.4, 8.6, 10.25), "metal", case, name="guard front")
    g.box((7.75, 7.9, 10.7), (7.95, 8.6, 10.95), "metal", BLACK, name="front trigger")
    g.box((8.05, 7.9, 11.2), (8.25, 8.6, 11.45), "metal", BLACK, name="rear trigger")
    g.box((7.3, 6.0, 11.4), (8.7, 8.6, 12.8), "wood", WALNUT, rot=("x", -22.5, (8, 8.6, 12.1)), name="grip")
    stock(g, 11.6, WALNUT, pad=DARK, pad_material="metal")
    g.port = (8.0, 11.6, 8.8)
    return g


def sniper():
    # a bolt action in an olive chassis: fluted heavy barrel, side bolt, scope on rings and a bipod
    olive, dolive = 0x4E5A3A, 0x3C4630
    g = Gun("sniper", "Sniper")
    g.box((7.6, 9.9, -8), (8.4, 10.7, 4.5), "metal", BLACK, name="barrel")
    g.box((7.3, 9.6, -9.2), (8.7, 11.0, -8), "vents", DARK, name="muzzle brake")
    g.box((7.35, 9.6, 4), (8.65, 11.0, 11.2), "metal", DARK, name="receiver")
    g.box((7.5, 9.8, 11.2), (8.5, 10.8, 12.0), "metal", DARK, name="bolt shroud")
    g.box((8.65, 10.1, 9.6), (9.5, 10.4, 10.0), "metal", STEEL, name="bolt handle")
    g.box((9.3, 9.7, 9.5), (9.9, 10.3, 10.1), "metal", BLACK, name="bolt knob")
    g.box((7.5, 11.0, 4.4), (8.5, 11.3, 11.0), "vents", BLACK, name="scope rail")
    g.box((7.1, 8.6, -2), (8.9, 10.0, 4), "paint", olive, name="forend")
    g.box((7.05, 8.9, -1.5), (8.95, 9.7, 3.5), "vents", dolive, name="forend slots")
    g.box((7.1, 8.3, 4), (8.9, 9.8, 11.0), "paint", olive, name="chassis")
    g.box((7.3, 7.2, 7.0), (8.7, 8.3, 8.8), "metal", BLACK, name="magazine")
    guard(g, 9.2, y=7.4, top=8.3)
    g.box((7.3, 5.6, 10.8), (8.7, 8.4, 12.2), "grip", olive, rot=("x", -22.5, (8, 8.4, 11.5)), name="grip")
    stock(g, 11.0, olive, material="paint", top=10.9)
    g.box((7.35, 10.9, 13.4), (8.65, 11.4, 16.8), "rubber", BLACK, name="cheek rest")
    g.box((7.6, 12.2, 3.8), (8.4, 13.0, 11.6), "metal", BLACK, name="scope tube")
    g.box((7.3, 11.9, 2.2), (8.7, 13.3, 3.8), "metal", DARK, name="objective bell")
    g.box((7.4, 12.0, 2.15), (8.6, 13.2, 2.2), "lens", 0x2A8FB8, name="objective lens")
    g.box((7.4, 12.0, 11.6), (8.6, 13.2, 13.0), "rubber", BLACK, name="eyepiece")
    g.box((7.75, 13.0, 7.0), (8.25, 13.6, 7.8), "metal", STEEL, name="elevation turret")
    g.box((8.4, 12.35, 7.0), (8.9, 12.85, 7.8), "metal", STEEL, name="windage turret")
    g.box((7.45, 11.3, 5.2), (8.55, 13.15, 5.8), "metal", DARK, name="front ring")
    g.box((7.45, 11.3, 9.4), (8.55, 13.15, 10.0), "metal", DARK, name="rear ring")
    g.box((7.4, 8.3, -1.8), (8.6, 8.7, -1.0), "metal", BLACK, name="bipod mount")
    g.box((7.05, 5.2, -1.6), (7.45, 8.6, -1.2), "metal", DARK, rot=("z", -22.5, (7.25, 8.6, -1.4)), name="bipod left")
    g.box((8.55, 5.2, -1.6), (8.95, 8.6, -1.2), "metal", DARK, rot=("z", 22.5, (8.75, 8.6, -1.4)), name="bipod right")
    g.port = (8.9, 10.8, 7.2)
    return g


ROCKET_OLIVE = 0x59623A
# the round that sits in the launcher's muzzle: (z1, z2, radius, material, colour, name)
ROCKET = [(-12.6, -11.6, 0.4, "metal", STEEL, "fuze"), (-11.6, -10.6, 0.9, "paint", ROCKET_OLIVE, "nose"),
          (-10.6, -9.4, 1.5, "paint", ROCKET_OLIVE, "ogive"), (-9.4, -7.4, 2.1, "paint", ROCKET_OLIVE, "warhead"),
          (-7.4, -6.2, 1.6, "paint", ROCKET_OLIVE, "warhead taper"), (-6.2, -5.2, 1.0, "paint", ROCKET_OLIVE, "warhead base"),
          (-5.2, -2.2, 0.6, "metal", BLACK, "motor")]
ROCKET_PARTS = {r[5] for r in ROCKET}


def rocket():
    """The rocket on its own, centred, for the one that flies out of the launcher."""
    c = Casing("rocket", "Rocket")
    mid = (ROCKET[0][0] + ROCKET[-1][1]) / 2
    for z1, z2, r, material, colour, name in ROCKET:
        c.section(z1 - mid + 8, z2 - mid + 8, r * 2, material, colour, name)
    # fins flick out behind the motor once it is clear of the tube
    tail = ROCKET[-1][1] - mid + 8
    c.box((7.9, 6.4, tail - 1.2), (8.1, 9.6, tail), "metal", BLACK, name="fins vertical")
    c.box((6.4, 7.9, tail - 1.2), (9.6, 8.1, tail), "metal", BLACK, name="fins horizontal")
    return c


def rocket_launcher():
    # an RPG-7: onion warhead on a thin steel tube, banded wooden heat guards, two grips, side optic, flared exhaust
    olive, wood = 0x59623A, 0x8A4F2A
    g = Gun("rocket_launcher", "Rocket Launcher")

    def ring(z1, z2, r, material, colour, name, cy=10.6):
        g.box((8 - r, cy - r, z1), (8 + r, cy + r, z2), material, colour, name=name)

    for args in ROCKET:
        ring(*args)
    ring(-2.6, -1.4, 1.3, "metal", BLACK, "muzzle")
    ring(-1.4, 14, 1.1, "metal", DARK, "tube")
    ring(1.2, 5.4, 1.45, "wood", wood, "front heat guard")
    ring(1.4, 1.7, 1.55, "metal", BLACK, "front guard band")
    ring(5.4, 6.0, 1.3, "metal", BLACK, "guard band")
    ring(6.0, 10.4, 1.45, "wood", wood, "rear heat guard")
    ring(9.9, 10.2, 1.55, "metal", BLACK, "rear guard band")
    ring(14, 15.4, 1.4, "metal", DARK, "venturi")
    ring(15.4, 16.6, 1.8, "metal", DARK, "exhaust")
    ring(16.6, 17.6, 2.2, "metal", BLACK, "exhaust bell")
    g.box((7.75, 11.7, -1.2), (8.25, 12.7, -0.6), "metal", BLACK, name="front sight")
    g.box((7.6, 12.05, 5.4), (8.4, 12.6, 6.0), "metal", BLACK, name="rear sight")
    g.box((9.05, 11.3, 3.8), (9.45, 11.9, 6.8), "metal", BLACK, name="optic mount")
    g.box((9.45, 10.9, 3.2), (10.9, 12.5, 7.4), "metal", BLACK, name="optic")
    g.box((9.6, 11.05, 3.15), (10.75, 12.35, 3.2), "lens", 0x2A8FB8, name="optic lens")
    g.box((9.55, 11.0, 7.4), (10.8, 12.4, 8.4), "rubber", BLACK, name="optic eyecup")
    g.box((7.35, 6.2, 3.6), (8.65, 9.5, 4.9), "grip", GRIPC, rot=("x", -22.5, (8, 9.5, 4.25)), name="grip")
    g.box((7.55, 7.7, 2.2), (8.45, 7.95, 3.6), "metal", BLACK, name="trigger guard")
    g.box((7.55, 7.7, 2.2), (8.45, 9.5, 2.45), "metal", BLACK, name="guard front")
    g.box((7.85, 8.2, 2.9), (8.15, 9.5, 3.2), "metal", BLACK, name="trigger")
    g.box((7.35, 6.4, 8.2), (8.65, 9.5, 9.5), "grip", GRIPC, rot=("x", -22.5, (8, 9.5, 8.85)), name="rear grip")
    return g


def flamethrower():
    # a handheld wand: perforated heat shield, igniter under the nozzle, valve body over a strapped fuel tank
    red, dred, tank = 0x9C2B23, 0x6E1E18, 0xD9A12B
    g = Gun("flamethrower", "Flamethrower")
    g.box((7.3, 9.6, -5), (8.7, 11.0, -3.6), "vents", STEEL, name="nozzle")
    g.box((7.55, 9.85, -5.3), (8.45, 10.75, -5), "metal", BLACK, name="nozzle tip")
    g.box((7.5, 8.6, -4.6), (8.5, 9.5, -2.2), "metal", DARK, name="igniter")
    g.box((7.6, 8.7, -4.8), (8.4, 9.4, -4.6), "glow", 0xFF8A1E, glow=True, name="pilot light")
    g.box((7.55, 9.9, -3.6), (8.45, 10.8, 5), "metal", DARK, name="barrel")
    g.box((7.25, 9.6, -2.2), (8.75, 11.1, 3.2), "vents", STEEL, name="heat shield")
    g.box((7.45, 6.8, 1.2), (8.55, 9.6, 2.4), "rubber", BLACK, name="front grip")
    g.box((7.1, 9.0, 5), (8.9, 11.4, 10.4), "paint", red, name="body")
    g.box((7.05, 10.2, 5.5), (8.95, 11.1, 9.9), "vents", dred, name="heat vents")
    g.box((7.6, 11.4, 6.4), (8.4, 11.9, 7.2), "metal", STEEL, name="valve")
    g.box((7.0, 6.6, 2.8), (9.0, 8.9, 9.2), "paint", tank, name="fuel tank")
    g.box((7.2, 6.8, 2.5), (8.8, 8.7, 2.8), "metal", DARK, name="tank front cap")
    g.box((7.2, 6.8, 9.2), (8.8, 8.7, 9.5), "metal", DARK, name="tank rear cap")
    g.box((6.95, 6.55, 4.4), (9.05, 8.95, 4.8), "metal", DARK, name="front strap")
    g.box((6.95, 6.55, 7.2), (9.05, 8.95, 7.6), "metal", DARK, name="rear strap")
    g.box((8.9, 10.0, 7.4), (9.15, 10.8, 8.2), "paint", 0xE8E8E8, name="gauge")
    g.box((9.0, 7.6, 8.4), (9.5, 9.6, 9.0), "rubber", BLACK, name="hose")
    g.box((7.85, 8.3, 9.6), (8.15, 9.0, 9.9), "metal", BLACK, name="trigger")
    g.box((7.3, 5.4, 10.2), (8.7, 9, 11.6), "grip", GRIPC, rot=("x", -22.5, (8, 9, 10.9)), name="grip")
    g.box((7.7, 10.2, 10.4), (8.3, 10.8, 15.6), "metal", DARK, name="stock tube")
    g.box((7.7, 8.6, 12.8), (8.3, 9.2, 15.6), "metal", DARK, name="stock strut")
    g.box((7.3, 8.3, 15.6), (8.7, 11.1, 16.2), "rubber", BLACK, name="butt pad")
    return g


def blow_dart():
    g = Gun("blow_dart", "Blow Dart")
    g.box((7.45, 9.45, -4), (8.55, 10.55, 15), "bamboo", 0x9DB35A, name="tube")
    g.box((7.25, 9.25, 1), (8.75, 10.75, 1.8), "wood", 0x7A5A2E, name="binding front")
    g.box((7.3, 9.3, 5.5), (8.7, 10.7, 10.5), "grip", 0x6B4A2A, name="leather wrap")
    g.box((7.25, 9.25, 12), (8.75, 10.75, 12.8), "wood", 0x7A5A2E, name="binding back")
    g.box((7.2, 9.2, 14), (8.8, 10.8, 16.5), "wood", 0x5A3A1E, name="mouthpiece")
    g.box((7.75, 9.75, -5.2), (8.25, 10.25, -4), "metal", LIGHT, name="dart tip")
    g.box((7.6, 9.6, -4.1), (8.4, 10.4, -3.6), "paint", 0xC0392B, name="dart feather")
    g.box((7.9, 8.2, 3.2), (8.1, 9.45, 3.4), "wood", 0x5A3A1E, name="cord")
    g.box((7.75, 7.2, 3.0), (8.25, 8.2, 3.6), "paint", 0xE0C060, name="charm")
    g.box((7.7, 6.9, 3.1), (8.3, 7.2, 3.5), "paint", 0xC0392B, name="charm tassel")
    return g


def zombie_soaker():
    # a pump water blaster: reservoir on top with a window, pump under the nozzle, chunky trigger guard
    blue, dblue, orange, dorange, yellow = 0x2F6FD6, 0x1F4FA0, 0xF08A24, 0xC86A14, 0xF4D03F
    g = Gun("zombie_soaker", "Zombie Soaker")
    g.box((7.1, 9.0, 2.0), (8.9, 11.6, 12.6), "paint", blue, name="body")
    g.box((7.3, 11.6, 2.4), (8.7, 11.9, 12.2), "paint", blue, name="body top")
    g.box((7.05, 9.8, 3), (8.95, 10.3, 11.6), "paint", yellow, name="side stripe")
    g.box((6.9, 11.9, 5.0), (9.1, 14.4, 11.6), "paint", orange, name="tank")
    g.box((7.1, 14.4, 5.4), (8.9, 14.7, 11.2), "paint", orange, name="tank top")
    g.box((6.85, 12.3, 5.6), (6.9, 14.0, 10.8), "lens", 0x7FD4FF, name="tank window")
    g.box((7.4, 14.7, 9.6), (8.6, 15.3, 10.6), "paint", yellow, name="tank cap")
    g.box((7.5, 9.9, -1.6), (8.5, 10.9, 2.0), "paint", yellow, name="nozzle")
    g.box((7.35, 9.75, -2.0), (8.65, 11.05, -1.6), "paint", orange, name="nozzle ring")
    g.box((7.75, 10.15, -2.05), (8.25, 10.65, -2.0), "metal", BLACK, name="nozzle hole")
    g.box((7.15, 7.6, -0.6), (8.85, 9.2, 4.2), "paint", orange, name="pump")
    for z in (0.4, 1.4, 2.4):
        g.box((7.1, 8.0, z), (8.9, 8.8, z + 0.3), "paint", dorange, name=f"pump groove {z}")
    g.box((7.7, 8.2, 4.2), (8.3, 8.7, 6.6), "metal", STEEL, name="pump rod")
    guard(g, 8.4, colour=yellow, y=7.2, top=9.0)
    g.box((7.3, 5.4, 10.2), (8.7, 9, 11.6), "grip", dblue, rot=("x", -22.5, (8, 9, 10.9)), name="grip")
    g.box((7.25, 9.3, 12.6), (8.75, 11.4, 15.2), "paint", blue, name="rear")
    g.box((7.2, 9.2, 15.2), (8.8, 11.5, 15.6), "paint", yellow, name="rear cap")
    return g


def zombie_zapper():
    body, coil, trim = 0x2B2740, 0x4FF5FF, 0x6B6788
    g = Gun("zombie_zapper", "Zombie Zapper")
    g.box((7, 9, 4.5), (9, 11.8, 13), "metal", body, name="body")
    g.box((7.4, 11.8, 5), (8.6, 12.2, 12.5), "vents", trim, name="top rail")
    g.box((7.05, 9.6, 5), (8.95, 10.6, 12), "vents", 0x1C1A2B, name="side vents")
    g.box((7.3, 9.4, 3.0), (8.7, 11.4, 4.5), "metal", trim, name="emitter housing")
    g.box((7.6, 9.8, -2), (8.4, 10.6, 3.0), "glow", coil, glow=True, name="core")
    for i, z in enumerate((-1.6, 0.4, 2.4)):
        g.box((6.6, 8.6, z), (9.4, 11.8, z + 0.6), "metal", trim, name=f"coil ring {i}")
        g.box((6.75, 8.75, z + 0.6), (9.25, 11.65, z + 1.1), "glow", coil, glow=True, name=f"coil glow {i}")
    g.box((7.7, 11.4, -2.6), (8.3, 11.9, 3.0), "metal", trim, name="top prong")
    g.box((7.7, 8.5, -2.6), (8.3, 9.0, 3.0), "metal", trim, name="bottom prong")
    g.box((7.75, 11.45, -3.0), (8.25, 11.85, -2.6), "glow", coil, glow=True, name="top prong tip")
    g.box((7.75, 8.55, -3.0), (8.25, 8.95, -2.6), "glow", coil, glow=True, name="bottom prong tip")
    g.box((7.75, 12.2, 6), (8.25, 13.6, 11), "metal", trim, name="fin")
    g.box((7.85, 13.6, 6.5), (8.15, 14.2, 7.2), "glow", coil, glow=True, name="antenna tip")
    g.box((9, 9.4, 7.5), (9.6, 11.2, 11), "glow", 0x9B5CFF, glow=True, name="battery")
    g.box((8.95, 9.2, 7.2), (9.7, 11.4, 7.5), "metal", trim, name="battery cap")
    guard(g, 8.8, colour=trim, y=7.6, top=9.0)
    g.box((7.3, 5.4, 10.4), (8.7, 9, 11.8), "grip", GRIPC, rot=("x", -22.5, (8, 9, 11)), name="grip")
    g.box((7.4, 8.4, 13), (8.6, 10.8, 16), "metal", body, name="stock")
    g.box((7.2, 8.2, 16), (8.8, 11.0, 16.5), "metal", trim, name="butt")
    return g


def elder_gun():
    prism, dark, eye = 0x5DA99A, 0x2E5C57, 0xE86A8A
    g = Gun("elder_gun", "Elder Gun")
    g.box((7, 9, 4), (9, 11.8, 13), "prismarine", prism, name="body")
    g.box((7.1, 9.1, -0.5), (8.9, 11.7, 4), "prismarine", dark, name="head")
    g.box((7.4, 9.6, -0.65), (8.6, 11.2, -0.5), "glow", eye, glow=True, name="eye")
    g.box((7.8, 10.1, -0.7), (8.2, 10.7, -0.65), "metal", BLACK, name="pupil")
    for i, (x, y, z) in enumerate(((7.85, 11.7, 1), (7.85, 11.8, 6), (7.85, 11.8, 10))):
        g.box((x, y, z), (x + 0.3, y + 1.2, z + 0.3), "paint", 0xE9A33B, name=f"spike {i}")
    for i, x in enumerate((6.4, 9.0)):
        g.box((x, 10.2, 2), (x + 0.6, 10.5, 2.3), "paint", 0xE9A33B, name=f"side spike {i}")
        g.box((x if i == 0 else 9.0, 9.6, 7), (6.9 if i == 0 else 9.5, 11.2, 11), "prismarine", dark, name=f"fin {i}")
    guard(g, 8.0, colour=dark, y=7.6, top=9.0)
    g.box((7.3, 5.4, 10), (8.7, 9, 11.4), "grip", dark, rot=("x", -22.5, (8, 9, 10.7)), name="grip")
    g.box((7.4, 8.4, 13), (8.6, 10.8, 16.5), "prismarine", dark, name="tail")
    g.box((7.6, 10.8, 16.5), (8.4, 12.6, 17.4), "prismarine", prism, name="tail fin")
    g.box((7.6, 6.6, 16.5), (8.4, 8.4, 17.4), "prismarine", prism, name="tail fin low")
    return g


def gold_digger():
    gold, dgold = 0xE8B83A, 0x9C7417
    g = Gun("gold_digger", "Gold Digger")
    g.box((7, 9, 7), (9, 11.8, 13), "gold", gold, name="body")
    g.box((7.05, 10.2, 7.5), (8.95, 11.2, 12.5), "vents", dgold, name="vents")
    g.box((7.1, 9.1, 4.5), (8.9, 11.7, 7), "metal", STEEL, name="drill base")
    g.box((7.35, 9.35, 2.5), (8.65, 11.45, 4.5), "metal", LIGHT, name="drill mid")
    g.box((7.6, 9.7, 0.8), (8.4, 11.1, 2.5), "metal", LIGHT, name="drill front")
    g.box((7.85, 10.1, -0.5), (8.15, 10.7, 0.8), "metal", 0xF2F4F6, name="drill tip")
    for i, (z, y) in enumerate(((3.0, 11.45), (1.2, 11.1), (3.8, 9.15), (1.8, 9.5))):
        g.box((7.9, y - 0.2, z), (8.1, y + 0.2, z + 0.6), "metal", STEEL, name=f"flute {i}")
    for i, z in enumerate((5.4, 6.4)):
        g.box((7.0, 9.0, z), (9.0, 11.8, z + 0.3), "gold", dgold, name=f"band {i}")
    guard(g, 8.8, colour=dgold, y=7.6, top=9.0)
    g.box((7.3, 5.4, 10.4), (8.7, 9, 11.8), "grip", 0x3A2A10, rot=("x", -22.5, (8, 9, 11)), name="grip")
    g.box((6.4, 11.8, 9), (9.6, 12.4, 10), "gold", dgold, name="top handle base")
    g.box((7.6, 12.4, 8.5), (8.4, 13.4, 11.5), "grip", 0x3A2A10, name="top handle")
    g.box((7.4, 8.4, 13), (8.6, 10.8, 16), "gold", gold, name="stock")
    g.box((7.2, 8.2, 16), (8.8, 11.0, 16.5), "gold", dgold, name="butt")
    return g


def rainbow_rifle():
    # a clean white rifle with a rainbow handguard, a glowing light bar and a purple curved magazine
    colours = [0xE53935, 0xFB8C00, 0xFDD835, 0x43A047, 0x1E88E5, 0x8E24AA]
    white = 0xF2F2F2
    g = Gun("rainbow_rifle", "Rainbow Rifle")
    g.box((7.65, 9.8, -5), (8.35, 10.5, 0), "metal", white, name="barrel")
    g.box((7.5, 9.65, -5.6), (8.5, 10.65, -5), "paint", colours[0], name="muzzle")
    for i, c in enumerate(colours):
        g.box((7.2, 8.8, i), (8.8, 11.0, i + 1), "paint", c, name=f"band {i}")
    g.box((7.15, 8.6, 6), (8.85, 11.2, 12.2), "paint", white, name="receiver")
    g.box((7.4, 11.2, 6.4), (8.6, 11.8, 11.8), "glow", 0xFFFFFF, glow=True, name="light bar")
    g.box((8.85, 10.2, 7.4), (8.9, 10.9, 10.2), "paint", colours[4], name="ejection port")
    curve = ("x", 22.5, (8, 7.7, 8.4))
    g.box((7.2, 7.6, 7.0), (8.8, 8.6, 8.6), "paint", colours[5], name="magazine")
    g.box((7.2, 5.4, 6.8), (8.8, 7.7, 8.4), "paint", colours[4], rot=curve, name="magazine curve")
    guard(g, 9.0, colour=0x303030)
    g.box((7.3, 5.6, 11.0), (8.7, 8.6, 12.4), "grip", 0x303030, rot=("x", -22.5, (8, 8.6, 11.7)), name="grip")
    stock(g, 12.2, white, material="paint", pad=colours[0], pad_material="paint")
    return g



class Casing(Gun):
    """A spent case, lying along z with the mouth north. Drawn by the mod itself, so no hand transforms."""

    def section(self, z1, z2, d, material, colour, name):
        lo, hi = 8 - d / 2, 8 + d / 2
        self.box((lo, lo, z1), (hi, hi, z2), material, colour, name=name)
        return self

    def anchor(self):
        pass

    def display(self):
        return {"fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]}}


BRASS, HULL = 0xE0B54E, 0xB3261E


def case_body(c, length, d, neck_d, neck_len):
    z0 = 8 - length / 2
    c.section(z0 + length - 0.35, z0 + length, d + 0.15, "brass", BRASS, "rim")
    c.section(z0 + length - 0.6, z0 + length - 0.35, d - 0.12, "brass", 0xB08A38, "groove")
    body_end = z0 + neck_len + (0.6 if neck_len else 0)
    c.section(body_end, z0 + length - 0.6, d, "brass", BRASS, "case")
    if neck_len:
        c.section(z0 + neck_len, body_end, (d + neck_d) / 2, "brass", BRASS, "shoulder")
        c.section(z0, z0 + neck_len, neck_d, "brass", BRASS, "neck")
    c.box((8 - 0.35, 8 - 0.35, z0 + length - 0.01), (8 + 0.35, 8 + 0.35, z0 + length + 0.02), "primer", BRASS, name="primer")
    mouth = (neck_d if neck_len else d) * 0.62
    c.box((8 - mouth / 2, 8 - mouth / 2, z0 - 0.02), (8 + mouth / 2, 8 + mouth / 2, z0 + 0.2), "metal", 0x1A1410, name="mouth")
    return c


def casing_pistol():
    return case_body(Casing("casing_pistol", "Pistol casing"), 3.2, 1.6, 0, 0)


def casing_rifle():
    return case_body(Casing("casing_rifle", "Rifle casing"), 5.0, 1.5, 0.95, 1.4)


def casing_sniper():
    return case_body(Casing("casing_sniper", "Sniper casing"), 7.0, 2.0, 1.25, 1.9)


def shell_shotgun():
    c = Casing("shell_shotgun", "Shotgun shell")
    z0, length, d = 8 - 3.2, 6.4, 2.4
    c.section(z0 + length - 0.35, z0 + length, d + 0.25, "brass", BRASS, "rim")
    c.section(z0 + length - 1.8, z0 + length - 0.35, d + 0.08, "brass", BRASS, "head")
    c.section(z0, z0 + length - 1.8, d, "hull", HULL, "hull")
    c.box((8 - 0.9, 8 - 0.9, z0 - 0.02), (8 + 0.9, 8 + 0.9, z0 + 0.1), "crimp", HULL, name="crimp")
    c.box((8 - 0.45, 8 - 0.45, z0 + length - 0.01), (8 + 0.45, 8 + 0.45, z0 + length + 0.02), "primer", BRASS, name="primer")
    return c


CASINGS = [casing_pistol(), casing_rifle(), casing_sniper(), shell_shotgun()]

GUNS = [pistol(), rifle(), shotgun(), double_barrel(), sniper(), rocket_launcher(), flamethrower(), blow_dart(),
        zombie_soaker(), zombie_zapper(), elder_gun(), gold_digger(), rainbow_rifle()]


def write_png(path, rows):
    h, w = len(rows), len(rows[0])
    raw = b"".join(b"\x00" + b"".join(struct.pack("BBBB", *px) for px in row) for row in rows)
    def chunk(t, d):
        c = struct.pack(">I", len(d)) + t + d
        return c + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) \
        + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(data)


def main():
    for sub in ("items/zombies", "models/item/zombies", "textures/item/zombies"):
        os.makedirs(os.path.join(ROOT, sub), exist_ok=True)
    def write(name, model):
        with open(os.path.join(ROOT, "models/item/zombies", name + ".json"), "w") as f:
            json.dump(model, f, indent=1)
        with open(os.path.join(ROOT, "items/zombies", name + ".json"), "w") as f:
            json.dump({"model": {"type": "minecraft:model", "model": f"rainsstreamkit:item/zombies/{name}"}}, f, indent=1)

    ports = {}
    for gun in GUNS + CASINGS + [rocket()]:
        model, rows, size = gun.build()
        write(gun.name, model)
        write_png(os.path.join(ROOT, "textures/item/zombies", gun.name + ".png"), rows)
        print(f"{gun.name}: {len(gun.parts)} parts, {WIDTH}x{size} atlas")
        if gun.port:
            ports[gun.name] = {"port": [round(v, 3) for v in gun.port],
                               "translation": model["display"]["firstperson_righthand"]["translation"],
                               "scale": model["display"]["firstperson_righthand"]["scale"]}
        if gun.name in MOVING:
            # the moving part on its own, so the hand renderer can cycle it: the pistol slide, the shotgun pump
            parts, moving = MOVING[gun.name]
            for name, keep in ((gun.name + "_frame", False), (gun.name + "_" + moving, True)):
                write(name, dict(model, elements=[e for e in model["elements"] if (e["name"] in parts) == keep]))
        if gun.name == "rocket_launcher":
            # the same launcher without its round, and the round alone in the launcher's place for the reload
            for name, keep in (("rocket_launcher_empty", False), ("rocket_launcher_round", True)):
                variant = dict(model, elements=[e for e in model["elements"] if (e["name"] in ROCKET_PARTS) == keep])
                write(name, variant)
    # read by the mod to throw cases out of the port it draws in the hand
    with open(os.path.join(ROOT, "zombies_ports.json"), "w") as f:
        json.dump(ports, f, indent=1)


if __name__ == "__main__":
    main()
