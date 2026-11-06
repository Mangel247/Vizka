"""Corta el modelo en rodajas horizontales y mide el ancho y el fondo de cada una.

Sirve para saber a qué escala cabe cada pieza: dónde acaba la losa, cuánto
mide la roca a cada altura y cómo es la cueva.

    blender --background --factory-startup --python measure_slices.py -- <modelo>
"""
import sys

import bpy
from mathutils import Vector

src = sys.argv[sys.argv.index("--") + 1]
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.wm.obj_import(filepath=src)
obj = [o for o in bpy.context.scene.objects if o.type == "MESH"][0]
verts = [obj.matrix_world @ v.co for v in obj.data.vertices]

zmin = min(v.z for v in verts)
zmax = max(v.z for v in verts)
xmin = min(v.x for v in verts)
xmax = max(v.x for v in verts)
W = xmax - xmin
print(f"ancho total (X) = {W:.4f}; todo se da en fracciones de ese ancho")

N = 24
for i in range(N):
    z0 = zmin + (zmax - zmin) * i / N
    z1 = zmin + (zmax - zmin) * (i + 1) / N
    band = [v for v in verts if z0 <= v.z < z1]
    if not band:
        continue
    bx = (max(v.x for v in band) - min(v.x for v in band)) / W
    by = (max(v.y for v in band) - min(v.y for v in band)) / W
    cx = (sum(v.x for v in band) / len(band) - xmin) / W
    fy = (min(v.y for v in band) - min(v.y for v in verts)) / W
    print(f"z={((z0 - zmin) / W):.3f}-{((z1 - zmin) / W):.3f}  ancho={bx:.3f}  fondo={by:.3f}"
          f"  centroX={cx:.3f}  frente_desde_borde={fy:.3f}  ({len(band)} vertices)")
