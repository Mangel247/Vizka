"""Mapa de alturas visto desde arriba: dónde se ve la losa y dónde la roca.

    blender --background --factory-startup --python slab_map.py -- <modelo.obj> <ancho_mm>

Cada carácter son 2 mm. '.' = nada, '-' = losa (a su altura ±1 mm),
'#' = roca, '~' = losa más alta o más baja de lo normal.
"""
import sys

import bpy
from mathutils import Vector
from mathutils.bvhtree import BVHTree

argv = sys.argv[sys.argv.index("--") + 1:]
src, width = argv[0], float(argv[1])
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.wm.obj_import(filepath=src)
o = [x for x in bpy.context.scene.objects if x.type == "MESH"][0]
bpy.context.view_layer.objects.active = o
o.select_set(True)
bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
vs = [v.co for v in o.data.vertices]
mnx, mxx = min(v.x for v in vs), max(v.x for v in vs)
s = width / (mxx - mnx)
o.scale = (s, s, s)
bpy.ops.object.transform_apply(scale=True)
vs = [v.co for v in o.data.vertices]
mn = Vector((min(v.x for v in vs), min(v.y for v in vs), min(v.z for v in vs)))
mx = Vector((max(v.x for v in vs), max(v.y for v in vs), max(v.z for v in vs)))
cx, cy = (mn.x + mx.x) / 2, (mn.y + mx.y) / 2
bvh = BVHTree.FromObject(o, bpy.context.evaluated_depsgraph_get())
slab = 0.075 * width
print("y (frente abajo) / x de -40 a +40")
for j in range(20, -21, -1):
    y = cy + j * 2
    row = ""
    for i in range(-20, 21):
        x = cx + i * 2
        h = bvh.ray_cast(Vector((x, y, mx.z + 10)), Vector((0, 0, -1)))[0]
        if h is None:
            row += "."
        else:
            z = h.z - mn.z
            row += "-" if abs(z - slab) <= 1.0 else ("#" if z > slab + 3 else "~")
    print(f"{j * 2:+4d} {row}")
