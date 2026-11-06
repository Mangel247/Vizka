"""Mapa del hueco interior a una altura: dónde hay sitio y dónde pared.

    blender --background --factory-startup --python check_fit.py -- <hueco.stl> <z> [x0 x1 y0 y1]

Cada carácter es 1 mm (X horizontal, -Y abajo = frente). ' ' = hueco libre,
'#' = material. Si se da un rectángulo, se dibuja con 'o' donde cae en hueco
y 'X' donde choca con material.
"""
import sys

import bpy
from mathutils import Vector
from mathutils.bvhtree import BVHTree

a = sys.argv[sys.argv.index("--") + 1:]
src, z = a[0], float(a[1])
rect = [float(v) for v in a[2:6]] if len(a) >= 6 else None
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.wm.stl_import(filepath=src)
o = [x for x in bpy.context.scene.objects if x.type == "MESH"][0]
bvh = BVHTree.FromObject(o, bpy.context.evaluated_depsgraph_get())


def inside(x, y):
    """Dentro del hueco: un rayo hacia +X cruza su superficie un número impar de veces."""
    n, p = 0, Vector((x, y, z))
    while True:
        h = bvh.ray_cast(p, Vector((1, 0, 0)))[0]
        if h is None:
            return n % 2 == 1
        n += 1
        p = h + Vector((0.001, 0, 0))


hits = 0
for yy in range(30, -31, -1):
    row = ""
    for xx in range(-32, 33):
        free = inside(xx + 0.5, yy + 0.5)
        if rect and rect[0] <= xx + 0.5 <= rect[1] and rect[2] <= yy + 0.5 <= rect[3]:
            row += "o" if free else "X"
            hits += 0 if free else 1
        else:
            row += " " if free else "#"
    print(f"{yy:+4d} |{row}|")
if rect:
    print(f"choques: {hits} mm2 del rectangulo caen sobre material")
