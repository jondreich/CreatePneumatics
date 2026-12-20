#!/usr/bin/env python3
"""Generate a uniform Minecraft crafting-recipe sheet from recipe JSONs.

Renders real item/block models (flat sprites and cuboid models from resource JSONs)
with an isometric orthographic projection, Minecraft-style slots and the vanilla
bitmap font. Reusable across mods; see the minecraft-recipe-sheets skill.

Example:
  python3 .agents/skills/minecraft-recipe-sheets/scripts/generate_recipe_sheet.py \
    --mod-id create_pneumatics \
    --recipe-dir src/main/resources/data/create_pneumatics/recipe \
    --output docs/screenshots/05-recipes.png
"""
from __future__ import annotations
import argparse, io, json, math, os, sys, zipfile
from pathlib import Path
from PIL import Image, ImageDraw

# ---------------------------------------------------------------------------------------
# Resource loading
# ---------------------------------------------------------------------------------------
class Resources:
    def __init__(self, roots):
        # roots: list of Path (dirs) and zipfile.ZipFile
        self.dirs = [Path(r) for r in roots if isinstance(r, (str, Path))]
        self.zips = [r for r in roots if isinstance(r, zipfile.ZipFile)]

    def read_bytes(self, rel_path: str):
        for d in self.dirs:
            p = d / rel_path
            if p.is_file():
                return p.read_bytes()
        for z in self.zips:
            try:
                return z.read(rel_path)
            except KeyError:
                pass
        return None

    def exists(self, rel_path: str) -> bool:
        return self.read_bytes(rel_path) is not None

    def read_json(self, rel_path: str):
        b = self.read_bytes(rel_path)
        return json.loads(b.decode()) if b else None

    def read_image(self, rel_path: str):
        b = self.read_bytes(rel_path)
        return Image.open(io.BytesIO(b)).convert("RGBA") if b else None

    def names(self, prefix: str, suffix: str):
        seen = set()
        for d in self.dirs:
            p = d / prefix
            if p.exists():
                for f in p.rglob("*" + suffix):
                    seen.add(f.relative_to(d).as_posix())
        for z in self.zips:
            for n in z.namelist():
                if n.startswith(prefix) and n.endswith(suffix):
                    seen.add(n)
        return sorted(seen)


def find_first(pattern_list):
    for pat in pattern_list:
        import glob
        found = sorted(glob.glob(os.path.expanduser(pat)))
        if found:
            return found[-1]
    return None


def default_roots(mod_id):
    roots = []
    local = Path("src/main/resources")
    if local.is_dir():
        roots.append(local)
    # extra mod jars in build/libs (skip our own if assets come from local)
    # Create slim jar (contains assets/textures/models)
    create_jar = find_first([
        "~/.gradle/caches/modules-2/files-2.1/com.simibubi.create/create-1.21.1/*/*/*-slim.jar",
    ])
    if create_jar:
        roots.append(zipfile.ZipFile(create_jar))
    vanilla = find_first([
        "build/moddev/artifacts/neoforge-*-client-extra-aka-minecraft-resources.jar",
        "build/moddev/artifacts/neoforge-*-client-extra*.jar",
    ])
    if vanilla:
        roots.append(zipfile.ZipFile(vanilla))
    return roots


# ---------------------------------------------------------------------------------------
# Minecraft bitmap font
# ---------------------------------------------------------------------------------------
class MinecraftFont:
    def __init__(self, res: Resources):
        self.img = res.read_image("assets/minecraft/textures/font/ascii.png")
        data = res.read_json("assets/minecraft/font/include/default.json")
        self.char_map = {}
        if data:
            for prov in data.get("providers", []):
                if prov.get("type") == "bitmap" and prov.get("file") == "minecraft:font/ascii.png":
                    for row_idx, row in enumerate(prov.get("chars", [])):
                        for col_idx, ch in enumerate(row):
                            if ch != "\x00":
                                self.char_map[ch] = (col_idx, row_idx)
        self.cache = {}

    def glyph(self, ch):
        if ch not in self.cache:
            if ch == " ":
                self.cache[ch] = (None, 4)
            else:
                pos = self.char_map.get(ch)
                if pos is None:
                    pos = self.char_map.get("?")
                if pos is None:
                    self.cache[ch] = (None, 4)
                else:
                    cx, cy = pos
                    cell = self.img.crop((cx * 8, cy * 8, cx * 8 + 8, cy * 8 + 8))
                    # trim right transparent columns for variable width
                    alpha = cell.getchannel("A")
                    bbox = alpha.getbbox()
                    width = (bbox[2] if bbox else 0)
                    if width <= 0:
                        width = 3
                    glyph = cell.crop((0, 0, min(width, 8), 8))
                    self.cache[ch] = (glyph, min(width, 8) + 1)
        return self.cache[ch]

    def measure(self, text, scale=2):
        w = 0
        for ch in text:
            _, adv = self.glyph(ch)
            w += adv * scale
        return max(0, w - scale)

    def draw(self, target: Image.Image, text, x, y, scale=2, color=(255, 255, 255),
             shadow=(20, 20, 20), shadow_offset=True):
        px = target.load()
        cx = x
        for ch in text:
            glyph, adv = self.glyph(ch)
            if glyph is not None:
                g = glyph.load()
                for gy in range(glyph.height):
                    for gx in range(glyph.width):
                        if g[gx, gy][3] > 0:
                            if shadow and shadow_offset:
                                for dy in range(scale):
                                    for dx in range(scale):
                                        sx = cx + gx * scale + dx + scale
                                        sy = y + gy * scale + dy + scale
                                        if 0 <= sx < target.width and 0 <= sy < target.height:
                                            px[sx, sy] = shadow + (255,)
                            for dy in range(scale):
                                for dx in range(scale):
                                    tx = cx + gx * scale + dx
                                    ty = y + gy * scale + dy
                                    if 0 <= tx < target.width and 0 <= ty < target.height:
                                        px[tx, ty] = color + (255,)
            cx += adv * scale
        return cx - x


# ---------------------------------------------------------------------------------------
# Minecraft item/block model renderer
# ---------------------------------------------------------------------------------------
class ModelRenderer:
    def __init__(self, res: Resources):
        self.res = res
        self.model_cache = {}
        self.tex_cache = {}
        self.tag_cache = {}
        self.tag_items = {}
        self._scan_tags()

    # ---- tags -------------------------------------------------------------
    def _scan_tags(self):
        for rel in self.res.names("data/", "/tags/item"):
            if not rel.endswith(".json"):
                continue
            # data/<ns>/tags/item/<path>.json
            parts = rel.split("/")
            if len(parts) < 6 or parts[0] != "data" or parts[2] != "tags" or parts[3] != "item":
                continue
            ns = parts[1]
            path = "/".join(parts[4:-1])
            try:
                data = self.res.read_json(rel)
            except Exception:
                continue
            key = f"{ns}:{path}"
            vals = (data or {}).get("values", [])
            items = []
            for v in vals:
                if isinstance(v, str):
                    items.append(v)
                elif isinstance(v, dict) and isinstance(v.get("id"), str):
                    items.append(v["id"])
            self.tag_items.setdefault(key, items)

    def resolve_tag(self, tag_id, _seen=None):
        if tag_id.startswith("#"):
            tag_id = tag_id[1:]
        builtin = {
            "c:plates/brass": "create:brass_sheet",
            "c:ingots/brass": "create:brass_ingot",
            "c:glass_blocks/colorless": "minecraft:glass",
        }
        if tag_id in builtin:
            return builtin[tag_id]
        if tag_id in self.tag_cache:
            return self.tag_cache[tag_id]
        _seen = _seen or set()
        if tag_id in _seen:
            return None
        _seen.add(tag_id)
        if not tag_id.startswith("#"):
            tag_id = "#" + tag_id
        raw = tag_id[1:]
        candidates = self.tag_items.get(raw, [])
        for c in candidates:
            if c.startswith("#"):
                got = self.resolve_tag(c, _seen)
                if got:
                    self.tag_cache[tag_id] = got
                    return got
            else:
                if self.find_item_model(c):
                    self.tag_cache[tag_id] = c
                    return c
        return None

    # ---- models -----------------------------------------------------------
    def find_item_model(self, item_id):
        ns, path = split_id(item_id)
        return self.res.read_json(f"assets/{ns}/models/item/{path}.json")

    def find_block_model(self, model_id):
        ns, path = split_id(model_id)
        return self.res.read_json(f"assets/{ns}/models/block/{path}.json")

    def load_model(self, model_id):
        """Resolve a model id (e.g. create:block/shaft) into {textures, elements, parent_builtin}."""
        if model_id in self.model_cache:
            return self.model_cache[model_id]
        ns, path = split_id(model_id)
        data = None
        if path.startswith("item/") or path.startswith("block/"):
            data = self.res.read_json(f"assets/{ns}/models/{path}.json")
        if data is None:
            data = self.find_item_model(model_id) or self.find_block_model(model_id)
        if data is None:
            self.model_cache[model_id] = None
            return None
        parent_id = data.get("parent")
        parent = self.load_model(parent_id) if parent_id and not is_builtin_parent(parent_id) else None
        textures = dict(parent["textures"]) if parent else {}
        textures.update(data.get("textures", {}))
        elements = data.get("elements")
        if elements is None and parent:
            elements = parent.get("elements")
        parent_builtin = None
        if is_builtin_parent(parent_id):
            parent_builtin = parent_id
        elif parent and parent.get("parent_builtin"):
            parent_builtin = parent["parent_builtin"]
        resolved = {"textures": textures, "elements": elements, "parent_builtin": parent_builtin}
        self.model_cache[model_id] = resolved
        return resolved

    def resolve_texture(self, model, tex_ref):
        tex = tex_ref
        seen = set()
        while isinstance(tex, str) and tex.startswith("#"):
            if tex in seen:
                return None
            seen.add(tex)
            tex = model["textures"].get(tex[1:])
        if not isinstance(tex, str) or not tex:
            return None
        ns, path = split_id(tex)
        key = f"{ns}:{path}"
        if key in self.tex_cache:
            return self.tex_cache[key]
        img = self.res.read_image(f"assets/{ns}/textures/{path}.png")
        self.tex_cache[key] = img
        return img

    def render_icon(self, item_id, size=96):
        """Render item_id to a size x size RGBA icon using its real model/textures."""
        data = self.find_item_model(item_id)
        if data is None:
            return None, None
        model_id = item_id
        ns, path = split_id(item_id)
        model = self.load_model(f"{ns}:item/{path}") or self.load_model(item_id)
        if model is None:
            return None, None
        # Flat generated item?
        elements = model["elements"]
        pb = (model.get("parent_builtin") or "")
        if elements is None and ("generated" in pb or "item/generated" in pb):
            tex = self.resolve_texture(model, "#layer0")
            if tex is not None:
                return self._flat_icon(tex, size), None
        if elements is None:
            # Built-in cube model handling (cube_all, cube, cube_column, orientable etc.)
            tex = model["textures"]
            all_tex = tex.get("all") or tex.get("side") or tex.get("particle")
            if all_tex:
                elements = [{
                    "from": [0, 0, 0], "to": [16, 16, 16],
                    "faces": {f: {"texture": "#all"} for f in ("north", "east", "south", "west", "up", "down")},
                }]
                model["textures"]["all"] = all_tex
            elif "top" in tex and "side" in tex:
                elements = [{
                    "from": [0, 0, 0], "to": [16, 16, 16],
                    "faces": {
                        "up": {"texture": "#top"}, "down": {"texture": "#top"},
                        "north": {"texture": "#side"}, "east": {"texture": "#side"},
                        "south": {"texture": "#side"}, "west": {"texture": "#side"},
                    },
                }]
        if not elements:
            # fallback: flat layer0
            tex = self.resolve_texture(model, "#layer0")
            return (self._flat_icon(tex, size), None) if tex is not None else (None, None)
        icon = self._render_elements(model, elements, size)
        return icon, None

    def _flat_icon(self, tex: Image.Image, size):
        icon = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        target = int(round(size * 0.78))
        t = tex.resize((target, target), Image.Resampling.NEAREST)
        icon.alpha_composite(t, ((size - target) // 2, (size - target) // 2))
        return icon

    def _render_elements(self, model, elements, size):
        # True isometric projection basis (units: model pixels 0..16). All three axes are
        # equally foreshortened: 30 degrees up for x/z and straight up for y, so cubes keep
        # the standard isometric height:width ratio instead of looking squashed.
        iso = 30.0
        cos30 = math.cos(math.radians(30.0))
        EX = (iso * cos30, iso * 0.5)    # +x
        EZ = (-iso * cos30, iso * 0.5)   # +z
        EY = (0.0, -iso)                 # +y

        def rot_point(p, axis, angle, origin):
            if not angle:
                return p
            a = math.radians(angle)
            c, s = math.cos(a), math.sin(a)
            x, y, z = p[0] - origin[0], p[1] - origin[1], p[2] - origin[2]
            if axis == "x":
                y, z = y * c - z * s, y * s + z * c
            elif axis == "y":
                x, z = x * c + z * s, -x * s + z * c
            else:
                x, y = x * c - y * s, x * s + y * c
            return (x + origin[0], y + origin[1], z + origin[2])

        def rot_normal(n, axis, angle):
            if not angle:
                return n
            a = math.radians(angle)
            c, s = math.cos(a), math.sin(a)
            x, y, z = n
            if axis == "x":
                y, z = y * c - z * s, y * s + z * c
            elif axis == "y":
                x, z = x * c + z * s, -x * s + z * c
            else:
                x, y = x * c - y * s, x * s + y * c
            return (x, y, z)

        faces = []
        light_dir = (0.45, 0.85, 0.55)
        ld = math.sqrt(sum(v * v for v in light_dir))
        light_dir = tuple(v / ld for v in light_dir)

        for el in elements:
            frm = el.get("from", [0, 0, 0])
            to = el.get("to", [16, 16, 16])
            x1, y1, z1 = [min(frm[i], to[i]) for i in range(3)]
            x2, y2, z2 = [max(frm[i], to[i]) for i in range(3)]
            rot = el.get("rotation") or {}
            raxis = rot.get("axis", "y")
            rangle = rot.get("angle", 0)
            rorigin = rot.get("origin", [8, 8, 8])
            # face corners in vanilla FaceInfo vertex order so UV rotation (which shifts the UV
            # index per vertex) matches Minecraft's FaceBakery.
            face_defs = {
                "north": ((x2, y2, z1), (x2, y1, z1), (x1, y1, z1), (x1, y2, z1), (0, 0, -1)),
                "south": ((x1, y2, z2), (x1, y1, z2), (x2, y1, z2), (x2, y2, z2), (0, 0, 1)),
                "west":  ((x1, y2, z1), (x1, y1, z1), (x1, y1, z2), (x1, y2, z2), (-1, 0, 0)),
                "east":  ((x2, y2, z2), (x2, y1, z2), (x2, y1, z1), (x2, y2, z1), (1, 0, 0)),
                "up":    ((x1, y2, z1), (x1, y2, z2), (x2, y2, z2), (x2, y2, z1), (0, 1, 0)),
                "down":  ((x1, y1, z2), (x1, y1, z1), (x2, y1, z1), (x2, y1, z2), (0, -1, 0)),
            }
            el_faces = el.get("faces", {})
            for fname, (p0, p1, p2, p3, nrm) in face_defs.items():
                fd = el_faces.get(fname)
                if not fd:
                    continue
                tex_ref = fd.get("texture", "#missing")
                tex_img = self.resolve_texture(model, tex_ref)
                if tex_img is None:
                    continue
                uv = fd.get("uv")
                if not uv:
                    # default full face uv
                    uv = [0, 0, 16, 16]
                uv_rot = fd.get("rotation", 0)
                pts = [rot_point(p, raxis, rangle, rorigin) for p in (p0, p1, p2, p3)]
                n = rot_normal(nrm, raxis, rangle)
                if n[0] * 1 + n[1] * 1 + n[2] * 1 <= 1e-6:
                    continue
                depth = sum((p[0] + p[1] + p[2]) for p in pts) / 4.0
                shade = 0.58 + 0.42 * max(0.0, n[0] * light_dir[0] + n[1] * light_dir[1] + n[2] * light_dir[2])
                faces.append({"pts": pts, "uv": uv, "rot": uv_rot, "tex": tex_img, "depth": depth, "shade": shade})

        if not faces:
            return Image.new("RGBA", (size, size), (0, 0, 0, 0))

        # raw projection to compute bbox
        def proj_raw(p):
            return (p[0] * EX[0] + p[2] * EZ[0] + p[0] * 0, p[0] * EX[1] + p[2] * EZ[1] + p[1] * EY[1])
        # correct projection: x*EX + z*EZ + y*EY (EY has x=0)
        def proj(p):
            return (p[0] * EX[0] + p[2] * EZ[0] + p[1] * EY[0],
                    p[0] * EX[1] + p[2] * EZ[1] + p[1] * EY[1])

        all2d = [proj(p) for f in faces for p in f["pts"]]
        minx = min(p[0] for p in all2d); maxx = max(p[0] for p in all2d)
        miny = min(p[1] for p in all2d); maxy = max(p[1] for p in all2d)
        span = max(maxx - minx, maxy - miny)
        if span <= 0:
            return Image.new("RGBA", (size, size), (0, 0, 0, 0))
        target_span = size * 0.82
        scale = target_span / span
        offx = (size - (maxx - minx) * scale) / 2 - minx * scale
        offy = (size - (maxy - miny) * scale) / 2 - miny * scale

        def to_screen(p):
            q = proj(p)
            return (q[0] * scale + offx, q[1] * scale + offy)

        out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        opx = out.load()
        faces.sort(key=lambda f: f["depth"])
        for f in faces:
            sp = [to_screen(p) for p in f["pts"]]
            tex = f["tex"]
            tw, th = tex.size
            tpx = tex.load()
            u1, v1, u2, v2 = f["uv"]
            # Vanilla BlockFaceUV rotates UVs by cycling the corner index, not by rotating the
            # texture coordinate around (8,8).
            shift = (f["rot"] // 90) % 4
            face_uv = []
            for index in range(4):
                shifted = (index + shift) % 4
                u = u1 if shifted in (0, 1) else u2
                v = v1 if shifted in (0, 3) else v2
                face_uv.append((u, v))
            for tri in ((0, 1, 2), (0, 2, 3)):
                (ax, ay), (bx, by), (cx, cy) = sp[tri[0]], sp[tri[1]], sp[tri[2]]
                (uax, vay), (ubx, vby), (ucx, vcy) = face_uv[tri[0]], face_uv[tri[1]], face_uv[tri[2]]
                minx = max(0, int(math.floor(min(ax, bx, cx))))
                maxx = min(size - 1, int(math.ceil(max(ax, bx, cx))))
                miny = max(0, int(math.floor(min(ay, by, cy))))
                maxy = min(size - 1, int(math.ceil(max(ay, by, cy))))
                den = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy)
                if abs(den) < 1e-9:
                    continue
                for yy in range(miny, maxy + 1):
                    for xx in range(minx, maxx + 1):
                        px = xx + 0.5; py = yy + 0.5
                        w0 = ((by - cy) * (px - cx) + (cx - bx) * (py - cy)) / den
                        w1 = ((cy - ay) * (px - cx) + (ax - cx) * (py - cy)) / den
                        w2 = 1.0 - w0 - w1
                        if w0 < -1e-4 or w1 < -1e-4 or w2 < -1e-4:
                            continue
                        u = w0 * uax + w1 * ubx + w2 * ucx
                        v = w0 * vay + w1 * vby + w2 * vcy
                        u = max(0.0, min(15.999, u)); v = max(0.0, min(15.999, v))
                        sx = int(u * tw / 16.0); sy = int(v * th / 16.0)
                        c = tpx[sx, sy]
                        if c[3] == 0:
                            continue
                        r = max(0, min(255, int(c[0] * f["shade"])))
                        g = max(0, min(255, int(c[1] * f["shade"])))
                        b = max(0, min(255, int(c[2] * f["shade"])))
                        opx[xx, yy] = (r, g, b, c[3])
        return out


def split_id(item_id):
    if ":" in item_id:
        return item_id.split(":", 1)
    return "minecraft", item_id


def is_builtin_parent(parent_id):
    if not parent_id:
        return True
    return parent_id in (
        "builtin/generated", "minecraft:builtin/generated",
        "item/generated", "minecraft:item/generated",
        "block/block", "minecraft:block/block",
        "block/cube_all", "minecraft:block/cube_all",
        "block/cube", "minecraft:block/cube",
        "block/cube_column", "minecraft:block/cube_column",
        "block/cube_bottom_top", "minecraft:block/cube_bottom_top",
        "block/orientable", "minecraft:block/orientable",
    )


# ---------------------------------------------------------------------------------------
# Sheet rendering
# ---------------------------------------------------------------------------------------
BG = (20, 23, 28)
CARD = (31, 35, 42)
CARD_BORDER = (68, 76, 88)
GOLD = (244, 205, 122)
WHITE = (232, 234, 238)
GRAY = (156, 164, 174)
DARK = (18, 20, 24)

def draw_slot(sheet, d, x, y, slot_size, icon, count=None, font=None):
    # beveled Minecraft-like slot
    d.rectangle([x, y, x + slot_size - 1, y + slot_size - 1], fill=(52, 52, 52))
    d.rectangle([x + 2, y + 2, x + slot_size - 3, y + slot_size - 3], fill=(139, 139, 139))
    d.rectangle([x + 2, y + 2, x + slot_size - 3, y + 2], fill=(66, 66, 66))
    d.rectangle([x + 2, y + 2, x + 2, y + slot_size - 3], fill=(66, 66, 66))
    d.rectangle([x + 3, y + slot_size - 3, x + slot_size - 3, y + slot_size - 3], fill=(198, 198, 198))
    d.rectangle([x + slot_size - 3, y + 3, x + slot_size - 3, y + slot_size - 3], fill=(198, 198, 198))
    if icon is not None:
        isz = max(8, slot_size - (12 if slot_size >= 80 else 8))
        scaled = icon.resize((isz, isz), Image.Resampling.LANCZOS)
        sheet.alpha_composite(scaled, (x + (slot_size - isz) // 2, y + (slot_size - isz) // 2))
    if count and count > 1 and font:
        s = 2
        txt = str(count)
        w = font.measure(txt, s)
        font.draw(sheet, txt, x + slot_size - w - 4, y + slot_size - 8 * s - 3, scale=s, color=(255, 255, 255))


def draw_pixel_arrow(sheet, d, x, y, scale=3):
    """Crisp right-pointing arrow rendered from a tiny pixel mask."""
    W, H = 12, 9
    arr = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ad = ImageDraw.Draw(arr)
    shadow = (0, 0, 0, 160)
    # shaft + arrow head
    ad.rectangle([0 + 1, 3 + 1, 6 + 1, 5 + 1], fill=shadow)
    ad.polygon([(6, 1), (11, 4), (6, 7)], fill=shadow)
    ad.rectangle([0, 3, 6, 5], fill=(214, 218, 222, 255))
    ad.polygon([(5, 1), (10, 4), (5, 7)], fill=(214, 218, 222, 255))
    ad.line([(0, 5), (6, 5)], fill=(128, 132, 138, 255))
    ad.line([(5, 7), (10, 4)], fill=(128, 132, 138, 255))
    big = arr.resize((W * scale, H * scale), Image.Resampling.NEAREST)
    sheet.alpha_composite(big, (x, y))


def draw_legend(sheet, font, entries, x, y, max_w):
    """entries: list of (icon, name, sub). Two-line Minecraft-font legend; returns height."""
    cy = y
    for ic, name, sub in entries:
        if ic is not None:
            small = ic.resize((22, 22), Image.Resampling.LANCZOS)
            sheet.alpha_composite(small, (x, cy + 2))
        font.draw(sheet, name, x + 32, cy, scale=2, color=WHITE, shadow=False)
        if sub:
            font.draw(sheet, sub, x + 32, cy + 18, scale=1, color=GRAY, shadow=False)
        cy += 34
    return cy - y


def draw_rounded_card(d, x, y, w, h):
    d.rounded_rectangle([x, y, x + w, y + h], radius=10, fill=CARD, outline=CARD_BORDER, width=2)


def draw_recipe_row(sheet, d, font, pattern, icons, result_key, count, x, y, label_center_x=None, label=None,
                    slot=60, gap=5, arrow_w=36, rslot=88):
    rows = len(pattern)
    cols = max(len(r) for r in pattern)
    if cols == 0:
        return
    grid_w = cols * slot + (cols - 1) * gap
    grid_h = rows * slot + (rows - 1) * gap
    full_h = 3 * slot + 2 * gap
    cell_x0 = x + (3 * slot + 2 * gap - grid_w) // 2 if cols > 1 else x
    cell_y0 = y + (full_h - grid_h) // 2
    for r, row in enumerate(pattern):
        for c, key in enumerate(row):
            draw_slot(sheet, d, x + c * (slot + gap), y + r * (slot + gap), slot,
                      icons.get(key) if key else None, font=font)
    ax = x + 3 * slot + 2 * gap + 14
    draw_pixel_arrow(sheet, d, ax, y + full_h // 2 - 13, scale=3)
    rx = ax + arrow_w + 14
    ry = y + (full_h - rslot) // 2
    draw_slot(sheet, d, rx, ry, rslot, icons.get(result_key), count, font)
    return rx + rslot


def build_entries_for(rid, entries, renderer, icon_for, item_name, slot_icon_size):
    icons = {}
    legend = []
    seen = set()
    for pattern, key, count, f in entries:
        for sym, spec in key.items():
            ck = json.dumps(spec, sort_keys=True)
            # A list of alternatives shows the first one's icon and names them all.
            options = spec if isinstance(spec, list) else [spec]
            ic = icon_for(options[0])
            icons[sym] = ic
            icons["spec:" + ck] = ic
            if ck not in seen:
                seen.add(ck)
                labels, subs = [], []
                for option in options:
                    if "item" in option:
                        iid = option["item"]
                        labels.append(item_name(iid))
                        subs.append(iid)
                    else:
                        tag = option["tag"]
                        resolved = renderer.resolve_tag(tag)
                        labels.append(item_name(resolved) if resolved else tag)
                        subs.append("#" + tag)
                legend.append((ck, ic, " or ".join(labels), " / ".join(subs)))
    return icons, legend



def build_card_icons(rid, entries, renderer, icon_for, item_name):
    icons, legend = build_entries_for(rid, entries, renderer, icon_for, item_name, 64)
    icons["__result__"] = renderer.render_icon(rid, 84)[0]
    return icons, legend


def render_pipe_card(sheet, d, font, renderer, icon_for, item_name, card_x, card_y, card_w, card_h, rid, entries):
    draw_rounded_card(d, card_x, card_y, card_w, card_h)
    title = item_name(rid)
    font.draw(sheet, title, card_x + 26, card_y + 20, scale=3, color=GOLD)
    icons, legend = build_card_icons(rid, entries, renderer, icon_for, item_name)
    slot = 56; gap = 5; arrow_w = 40; rslot = 84
    full_w = 3 * slot + 2 * gap
    total = len(entries) * (full_w + 18 + arrow_w + 18 + rslot) + 34 * (len(entries) - 1)
    gx = card_x + (card_w - total) // 2
    gy = card_y + 74
    for idx, (pattern, key, count, f) in enumerate(entries):
        sym_map = {sym: "spec:" + json.dumps(spec, sort_keys=True) for sym, spec in key.items()}
        mapped = [[sym_map.get(ch) if ch not in (None, " ", "") else None for ch in row] for row in pattern]
        if len(pattern) > 1 and len(pattern[0]) == 1:
            label = "Vertical"
        elif len(pattern) == 1 and len(pattern[0]) > 1:
            label = "Horizontal"
        else:
            label = ""
        if label:
            lw = font.measure(label, 2)
            font.draw(sheet, label, gx + (full_w - lw) // 2, card_y + 50, scale=2, color=GRAY, shadow=False)
        draw_recipe_row(sheet, d, font, mapped, icons, "__result__", count, gx, gy, slot=slot, gap=gap,
                        arrow_w=arrow_w, rslot=rslot)
        gx += full_w + 18 + arrow_w + 18 + rslot + 34
    ly = card_y + card_h - 14 - len(legend) * 34
    draw_legend(sheet, font, [(ic, name, sub) for _, ic, name, sub in legend], card_x + (card_w - 380) // 2, ly, 600)


def render_machine_card(sheet, d, font, renderer, icon_for, item_name, card_x, card_y, card_w, card_h, rid, entries):
    draw_rounded_card(d, card_x, card_y, card_w, card_h)
    title = item_name(rid)
    font.draw(sheet, title, card_x + 24, card_y + 20, scale=3, color=GOLD)
    icons, legend = build_card_icons(rid, entries, renderer, icon_for, item_name)
    pattern, key, count, f = entries[0]
    sym_map = {sym: "spec:" + json.dumps(spec, sort_keys=True) for sym, spec in key.items()}
    mapped = [[sym_map.get(ch) if ch not in (None, " ", "") else None for ch in row] for row in pattern]
    slot = 58; gap = 5; arrow_w = 40; rslot = 92
    grid_w = 3 * slot + 2 * gap
    total = grid_w + 18 + arrow_w + 18 + rslot
    gx = card_x + (card_w - total) // 2
    gy = card_y + 78
    draw_recipe_row(sheet, d, font, mapped, icons, "__result__", count, gx, gy, slot=slot, gap=gap,
                    arrow_w=arrow_w, rslot=rslot)
    ly = card_y + card_h - 14 - len(legend) * 34
    draw_legend(sheet, font, [(ic, name, sub) for _, ic, name, sub in legend], card_x + 26, ly, card_w - 52)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--mod-id", default="create_pneumatics")
    ap.add_argument("--recipe-dir", default=None)
    ap.add_argument("--output", default="docs/screenshots/05-recipes.png")
    ap.add_argument("--title", default=None)
    ap.add_argument("--subtitle", default="Minecraft 1.21.1 | NeoForge | Create 6.0.10")
    args = ap.parse_args()

    mod_id = args.mod_id
    recipe_dir = Path(args.recipe_dir or f"src/main/resources/data/{mod_id}/recipe")
    res = Resources(default_roots(mod_id))
    font = MinecraftFont(res)
    renderer = ModelRenderer(res)
    lang = res.read_json(f"assets/{mod_id}/lang/en_us.json") or {}

    def item_name(item_id):
        if not item_id:
            return "?"
        ns, path = split_id(item_id)
        for pref in ("block", "item"):
            key = f"{pref}.{ns}.{path}"
            if key in lang:
                return lang[key]
        return path.replace("_", " ").title()

    groups_by_result = {}
    for f in sorted(recipe_dir.glob("*.json")):
        try:
            r = json.loads(f.read_text())
        except Exception:
            continue
        if r.get("type") != "minecraft:crafting_shaped":
            continue
        result = r["result"]
        rid = result["id"]
        count = int(result.get("count", 1))
        groups_by_result.setdefault(rid, []).append((r["pattern"], r["key"], count, f))
    if not groups_by_result:
        sys.exit("No shaped recipes found in " + str(recipe_dir))

    icon_cache = {}
    def icon_for(key_spec):
        ck = json.dumps(key_spec, sort_keys=True)
        if ck in icon_cache:
            return icon_cache[ck]
        if "item" in key_spec:
            item_id = key_spec["item"]
        elif "tag" in key_spec:
            item_id = renderer.resolve_tag(key_spec["tag"])
        else:
            item_id = None
        icon = renderer.render_icon(item_id, 84)[0] if item_id else None
        if icon is None:
            print("WARN: unresolved ingredient", key_spec, file=sys.stderr)
        icon_cache[ck] = icon
        return icon

    results = list(groups_by_result.keys())
    results.sort(key=lambda x: (0 if "pipe" in x else 1, x))
    pipe_rids = [r for r in results if "pipe" in r]
    machine_rids = [r for r in results if r not in pipe_rids]

    W = 1620
    margin = 30
    gap = 20
    top = 104
    row1_h = 356 if pipe_rids else 0
    row2_h = 470
    n = len(machine_rids)
    cols = 1 if n <= 1 else (2 if n in (2, 4) else 3)
    machine_rows = (n + cols - 1) // cols if n else 0
    H = top + row1_h + (gap if pipe_rids and machine_rids else 0) + machine_rows * row2_h + max(0, machine_rows - 1) * gap + margin
    sheet = Image.new("RGBA", (W, H), BG + (255,))
    d = ImageDraw.Draw(sheet)

    title = args.title or f"{mod_id.replace('_', ' ').title()} - Crafting Recipes"
    font.draw(sheet, title, margin, 26, scale=4, color=GOLD)
    font.draw(sheet, args.subtitle, margin + 2, 68, scale=2, color=GRAY, shadow=False)

    y = top
    if pipe_rids:
        for rid in pipe_rids:
            render_pipe_card(sheet, d, font, renderer, icon_for, item_name, margin, y, W - 2 * margin, row1_h, rid,
                             groups_by_result[rid])
            y += row1_h + gap
    if n:
        mgap = 20
        mw = (W - margin * 2 - mgap * (cols - 1)) // cols
        for i, rid in enumerate(machine_rids):
            cx = margin + (i % cols) * (mw + mgap)
            cy = y + (i // cols) * (row2_h + gap)
            render_machine_card(sheet, d, font, renderer, icon_for, item_name, cx, cy, mw, row2_h, rid,
                                groups_by_result[rid])

    out_path = Path(args.output)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    sheet.convert("RGB").save(out_path)
    print(f"Wrote {out_path} ({W}x{H})")

if __name__ == "__main__":
    main()
