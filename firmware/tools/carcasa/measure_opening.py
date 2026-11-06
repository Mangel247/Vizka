"""Mide la boca de la cueva lanzando rayos desde el frente.

Donde el rayo choca muy al fondo (o no choca), hay hueco: eso es la boca. Da
su centro y su tamaño en fracciones del ancho total, y cuánto se hunde.

    blender --background --factory-startup --python measure_opening.py -- <modelo>
"""
import sys

import bpy
from mathutils import Vector
from mathutils.bvhtree import BVHTree

src = sys.argv[sys.argv.index("--") + 1]
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.wm.obj_import(filepath=src)
obj = [o for o in bpy.context.scene.objects if o.type == "MESH"][0]
depsgraph = bpy.context.evaluated_depsgraph_get()
bvh = BVHTree.FromObject(obj, depsgraph)

vs = [obj.matrix_world @ v.co for v in obj.data.vertices]
xmin, xmax = min(v.x for v in vs), max(v.x for v in vs)
ymin, ymax = min(v.y for v in vs), max(v.y for v in vs)
zmin, zmax = min(v.z for v in vs), max(v.z for v in vs)
W = xmax - xmin

# Rejilla de rayos de frente (-Y es el frente en Blender, mirando hacia +Y).
N = 120
depth = {}
for i in range(N + 1):
    for k in range(N + 1):
        x = xmin + W * i / N
        z = zmin + (zmax - zmin) * k / N
        hit, _, _, dist = bvh.ray_cast(Vector((x, ymin - 0.1, z)), Vector((0, 1, 0)))
        depth[(i, k)] = (hit.y - ymin) if hit else None

# Superficie frontal típica de la roca a media altura: mediana de profundidades.
mid = [d for (i, k), d in depth.items() if d is not None and 0.3 * N < k < 0.7 * N and 0.3 * N < i < 0.7 * N]
mid.sort()
front = mid[len(mid) // 4] if mid else 0
deep = [(i, k) for (i, k), d in depth.items()
        if (d is None or d > front + 0.12 * W) and 0.15 * N < i < 0.85 * N and 0.15 * N < k < 0.85 * N]

if not deep:
    print("no se encontro la boca")
    sys.exit()
xs = [xmin + W * i / N for i, _ in deep]
zs = [zmin + (zmax - zmin) * k / N for _, k in deep]
ow, oh = max(xs) - min(xs), max(zs) - min(zs)
cx, cz = (max(xs) + min(xs)) / 2, (max(zs) + min(zs)) / 2
d_in = [depth[p] for p in deep if depth[p] is not None]
print(f"ancho total W = {W:.4f}")
print(f"boca: ancho={ow / W:.3f} W  alto={oh / W:.3f} W  centroX={(cx - xmin) / W:.3f} W  "
      f"centroZ={(cz - zmin) / W:.3f} W")
print(f"cara frontal a {front / W:.3f} W del borde; fondo de la cueva a {max(d_in) / W if d_in else 0:.3f} W")
