"""Beauty shots of the Stream Kit's Minecraft JSON gun models.

blender -b --python tools/weapons/render.py -- src/main/resources/assets/rainsstreamkit <out dir> <gun> [<gun> ...] [--fast]
"""
import json
import math
import os
import sys

import bpy
from mathutils import Matrix, Vector

argv = sys.argv[sys.argv.index("--") + 1:]
fast = "--fast" in argv
argv = [a for a in argv if a != "--fast"]
ASSETS, OUT, GUNS = argv[0], argv[1], argv[2:]
os.makedirs(OUT, exist_ok=True)


def tex_path(ref):
    ns, path = ref.split(":") if ":" in ref else ("minecraft", ref)
    return os.path.join(ASSETS, "textures", path + ".png")


# corners per face as seen from outside: top-left, top-right, bottom-right, bottom-left
def corners(face, a, b):
    x1, y1, z1 = a
    x2, y2, z2 = b
    return {
        "north": [(x2, y2, z1), (x1, y2, z1), (x1, y1, z1), (x2, y1, z1)],
        "south": [(x1, y2, z2), (x2, y2, z2), (x2, y1, z2), (x1, y1, z2)],
        "east": [(x2, y2, z2), (x2, y2, z1), (x2, y1, z1), (x2, y1, z2)],
        "west": [(x1, y2, z1), (x1, y2, z2), (x1, y1, z2), (x1, y1, z1)],
        "up": [(x1, y2, z1), (x2, y2, z1), (x2, y2, z2), (x1, y2, z2)],
        "down": [(x1, y1, z2), (x2, y1, z2), (x2, y1, z1), (x1, y1, z1)],
    }[face]


def material(name, path):
    mat = bpy.data.materials.get(name)
    if mat:
        return mat
    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    nt = mat.node_tree
    bsdf = nt.nodes["Principled BSDF"]
    img = nt.nodes.new("ShaderNodeTexImage")
    img.image = bpy.data.images.load(path)
    img.interpolation = "Closest"
    nt.links.new(img.outputs["Color"], bsdf.inputs["Base Color"])
    nt.links.new(img.outputs["Alpha"], bsdf.inputs["Alpha"])
    bsdf.inputs["Roughness"].default_value = 0.42
    bsdf.inputs["Specular IOR Level"].default_value = 0.6
    return mat


def build(gun):
    model = json.load(open(os.path.join(ASSETS, "models", "item", "zombies", gun + ".json")))
    textures = model["textures"]
    verts, faces, uvs, mats = [], [], [], []
    mat_index = {}
    for el in model["elements"]:
        rot = el.get("rotation")
        m = Matrix.Identity(3)
        origin = Vector((0, 0, 0))
        if rot and rot.get("angle"):
            m = Matrix.Rotation(math.radians(rot["angle"]), 3, rot["axis"].upper())
            origin = Vector(rot["origin"])
        for face, spec in el["faces"].items():
            ref = spec.get("texture", "#0").lstrip("#")
            while ref in textures and textures[ref].startswith("#"):
                ref = textures[ref].lstrip("#")
            path = tex_path(textures.get(ref, ref))
            if path not in mat_index:
                mat_index[path] = len(mat_index)
            u1, v1, u2, v2 = spec.get("uv", [0, 0, 16, 16])
            quad_uv = [(u1, v1), (u2, v1), (u2, v2), (u1, v2)]
            turn = spec.get("rotation", 0) // 90
            quad_uv = quad_uv[turn:] + quad_uv[:turn]
            base = len(verts)
            for c in corners(face, el["from"], el["to"]):
                p = m @ (Vector(c) - origin) + origin
                verts.append((p.x / 16, -p.z / 16, p.y / 16))  # Minecraft y-up to Blender z-up
            # TL, BL, BR, TR runs counter-clockwise from outside
            faces.append((base, base + 3, base + 2, base + 1))
            uvs.append([quad_uv[0], quad_uv[3], quad_uv[2], quad_uv[1]])
            mats.append(mat_index[path])
    mesh = bpy.data.meshes.new(gun)
    mesh.from_pydata(verts, [], faces)
    uv_layer = mesh.uv_layers.new()
    for poly, quad in zip(mesh.polygons, uvs):
        for loop, (u, v) in zip(poly.loop_indices, quad):
            uv_layer.data[loop].uv = (u / 16, 1 - v / 16)
        poly.material_index = mats[poly.index]
    for path in mat_index:
        mesh.materials.append(material(os.path.basename(path), path))
    obj = bpy.data.objects.new(gun, mesh)
    bpy.context.collection.objects.link(obj)
    return obj


def area(name, loc, size, energy, color, target):
    light = bpy.data.lights.new(name, "AREA")
    light.size = size
    light.energy = energy
    light.color = color
    obj = bpy.data.objects.new(name, light)
    obj.location = loc
    bpy.context.collection.objects.link(obj)
    direction = Vector(target) - Vector(loc)
    obj.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()


def flat(name, color, rough=0.6):
    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    bsdf = mat.node_tree.nodes["Principled BSDF"]
    bsdf.inputs["Base Color"].default_value = (*color, 1)
    bsdf.inputs["Roughness"].default_value = rough
    return mat


def scene_for(gun):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    scene.render.engine = "CYCLES"
    prefs = bpy.context.preferences.addons["cycles"].preferences
    for backend in ("OPTIX", "CUDA"):
        try:
            prefs.compute_device_type = backend
            prefs.get_devices()
            if any(d.type == backend for d in prefs.devices):
                for d in prefs.devices:
                    d.use = d.type == backend
                scene.cycles.device = "GPU"
                break
        except TypeError:
            continue
    scene.cycles.samples = 24 if fast else 160
    scene.cycles.use_denoising = True
    scene.render.resolution_x = 1600
    scene.render.resolution_y = 1000
    scene.render.resolution_percentage = 50 if fast else 100
    scene.view_settings.view_transform = "AgX"
    scene.view_settings.look = "AgX - Medium High Contrast"

    world = bpy.data.worlds.new("w")
    world.use_nodes = True
    world.node_tree.nodes["Background"].inputs["Color"].default_value = (0.012, 0.013, 0.015, 1)
    scene.world = world

    gun_obj = build(gun)
    # centre the gun, barrel along X, lying slightly turned towards the camera
    bpy.context.view_layer.update()
    box = [gun_obj.matrix_world @ Vector(c) for c in gun_obj.bound_box]
    lo = Vector((min(v.x for v in box), min(v.y for v in box), min(v.z for v in box)))
    hi = Vector((max(v.x for v in box), max(v.y for v in box), max(v.z for v in box)))
    size = hi - lo
    gun_obj.location = -(lo + hi) / 2
    bpy.ops.object.select_all(action="DESELECT")
    pivot = bpy.data.objects.new("pivot", None)
    bpy.context.collection.objects.link(pivot)
    gun_obj.parent = pivot
    length = max(size.x, size.y)
    scale = min(1.5 / length, 0.62 / size.z)
    pivot.scale = (scale, scale, scale)
    # the barrel runs along Blender Y (Minecraft Z); turn it to point left, show the right side
    pivot.rotation_euler = (0, 0, math.radians(-90 + 38))
    lift = 0.16 + size.z * scale / 2
    pivot.location = (0, 0, lift)

    # plinth and a curved backdrop
    bpy.ops.mesh.primitive_cube_add(size=1, location=(0, 0, -0.45))
    plinth = bpy.context.object
    plinth.scale = (1.15, 0.6, 0.9)
    bpy.ops.object.modifier_add(type="BEVEL")
    plinth.modifiers["Bevel"].width = 0.012
    plinth.modifiers["Bevel"].segments = 3
    plinth.data.materials.append(flat("plinth", (0.018, 0.019, 0.022), 0.25))

    bpy.ops.mesh.primitive_plane_add(size=30, location=(0, 0, -0.9))
    bpy.context.object.data.materials.append(flat("floor", (0.05, 0.053, 0.06), 0.9))
    bpy.ops.mesh.primitive_plane_add(size=30, location=(0, 6, 0), rotation=(math.radians(90), 0, 0))
    bpy.context.object.data.materials.append(flat("wall", (0.05, 0.053, 0.06), 0.9))

    # a soft key from above front left, a cool rim behind, a little fill
    area("key", (-1.6, -1.8, 2.6), 2.2, 420, (1.0, 0.97, 0.93), (0, 0, lift))
    area("rim", (1.8, 2.2, 1.6), 1.2, 380, (0.75, 0.85, 1.0), (0, 0, lift))
    area("fill", (2.4, -2.2, 0.6), 2.5, 70, (1.0, 1.0, 1.0), (0, 0, lift))
    spot = bpy.data.lights.new("pool", "SPOT")
    spot.energy = 45
    spot.spot_size = math.radians(30)
    spot.spot_blend = 0.6
    s = bpy.data.objects.new("pool", spot)
    s.location = (0, 0, 3.2)
    bpy.context.collection.objects.link(s)
    # a soft glow on the wall behind, so the gun stands out from the dark
    area("wash", (0, 3.0, -0.2), 4.0, 260, (0.8, 0.86, 1.0), (0, 6, 0.6))

    cam = bpy.data.cameras.new("cam")
    cam.lens = 60
    cam.dof.use_dof = True
    cam.dof.aperture_fstop = 4.0
    c = bpy.data.objects.new("cam", cam)
    c.location = (0.3, -3.5, 1.05)
    target = Vector((0, 0, lift * 0.72))
    c.rotation_euler = (target - c.location).to_track_quat("-Z", "Y").to_euler()
    cam.dof.focus_distance = (target - c.location).length
    bpy.context.collection.objects.link(c)
    scene.camera = c

    scene.render.filepath = os.path.join(OUT, gun + ".png")
    bpy.ops.render.render(write_still=True)


for gun in GUNS:
    scene_for(gun)
    print("RENDERED", gun)
