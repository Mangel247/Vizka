"""Inspecciona un modelo 3D (OBJ/GLB/STL) y renderiza vistas para revisarlo.

Uso (sin abrir la interfaz de Blender):
    blender --background --factory-startup --python inspect_model.py -- <modelo> <carpeta_salida>

Imprime medidas, triángulos y si la malla es cerrada (imprimible), y deja en
<carpeta_salida> cuatro vistas: frente, tres cuartos, lado y planta.
"""
import math
import os
import sys

import bmesh
import bpy
from mathutils import Vector

argv = sys.argv[sys.argv.index("--") + 1:]
src, out = argv[0], argv[1]
os.makedirs(out, exist_ok=True)

# ── Importar ──
bpy.ops.wm.read_factory_settings(use_empty=True)
ext = os.path.splitext(src)[1].lower()
if ext == ".obj":
    bpy.ops.wm.obj_import(filepath=src)
elif ext in (".glb", ".gltf"):
    bpy.ops.import_scene.gltf(filepath=src)
elif ext == ".stl":
    bpy.ops.wm.stl_import(filepath=src)
else:
    sys.exit(f"formato no soportado: {ext}")

meshes = [o for o in bpy.context.scene.objects if o.type == "MESH"]
bpy.ops.object.select_all(action="DESELECT")
for o in meshes:
    o.select_set(True)
bpy.context.view_layer.objects.active = meshes[0]
if len(meshes) > 1:
    bpy.ops.object.join()
obj = bpy.context.view_layer.objects.active
bpy.ops.object.transform_apply(location=False, rotation=True, scale=True)

# ── Medidas y salud de la malla ──
corners = [obj.matrix_world @ Vector(c) for c in obj.bound_box]
mn = Vector((min(c.x for c in corners), min(c.y for c in corners), min(c.z for c in corners)))
mx = Vector((max(c.x for c in corners), max(c.y for c in corners), max(c.z for c in corners)))
size = mx - mn

bm = bmesh.new()
bm.from_mesh(obj.data)
non_manifold = sum(1 for e in bm.edges if not e.is_manifold)
boundary = sum(1 for e in bm.edges if e.is_boundary)
tris = sum(len(f.verts) - 2 for f in bm.faces)
islands = 0
seen = set()
for v in bm.verts:
    if v.index in seen:
        continue
    islands += 1
    stack = [v]
    while stack:
        cur = stack.pop()
        if cur.index in seen:
            continue
        seen.add(cur.index)
        stack.extend(e.other_vert(cur) for e in cur.link_edges)
volume = bm.calc_volume(signed=False)
bm.free()

print("=== MODELO ===")
print(f"objetos importados: {len(meshes)}")
print(f"medidas (unidades del archivo): X={size.x:.4f}  Y={size.y:.4f}  Z={size.z:.4f}")
print(f"triangulos: {tris}")
print(f"piezas sueltas: {islands}")
print(f"aristas no-manifold: {non_manifold}  (de borde abierto: {boundary})")
print(f"volumen aprox (unidades^3): {volume:.6f}")
print(f"cerrada e imprimible tal cual: {'SI' if non_manifold == 0 else 'NO'}")

# ── Vistas ──
center = (mn + mx) / 2
radius = max(size) * 1.6
scene = bpy.context.scene
scene.render.engine = "BLENDER_WORKBENCH"
scene.display.shading.light = "STUDIO"
scene.display.shading.color_type = "SINGLE"
scene.display.shading.single_color = (0.78, 0.72, 0.62)
scene.display.shading.show_cavity = True
scene.render.resolution_x = scene.render.resolution_y = 900
scene.world = bpy.data.worlds.new("w")
scene.world.color = (1, 1, 1)

cam_data = bpy.data.cameras.new("cam")
cam_data.type = "ORTHO"
cam_data.ortho_scale = max(size) * 1.35
cam = bpy.data.objects.new("cam", cam_data)
scene.collection.objects.link(cam)
scene.camera = cam


def shot(name, direction):
    d = Vector(direction).normalized()
    cam.location = center + d * radius
    cam.rotation_euler = (center - cam.location).to_track_quat("-Z", "Y").to_euler()
    scene.render.filepath = os.path.join(out, name)
    bpy.ops.render.render(write_still=True)


# Convención de Blender: -Y es el frente, Z arriba.
shot("vista_frente.png", (0, -1, 0.08))
shot("vista_tres_cuartos.png", (0.8, -1, 0.6))
shot("vista_lado.png", (1, 0, 0.08))
shot("vista_planta.png", (0, -0.01, 1))
print(f"vistas -> {out}")
