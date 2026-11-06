"""¿Atraviesan la pared los huecos? Rayos desde fuera por donde deberían estar.

    blender --background --factory-startup --python probe_holes.py -- <carcasa_roca.stl>
"""
import sys

import bpy
from mathutils import Vector
from mathutils.bvhtree import BVHTree

src = sys.argv[sys.argv.index("--") + 1]
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.wm.stl_import(filepath=src)
o = [x for x in bpy.context.scene.objects if x.type == "MESH"][0]
bvh = BVHTree.FromObject(o, bpy.context.evaluated_depsgraph_get())


def probe(name, origin, direction):
    h = bvh.ray_cast(Vector(origin), Vector(direction).normalized())[0]
    print(f"PROBE {name}: primer choque en {tuple(round(c, 1) for c in h) if h else 'NINGUNO (atraviesa)'}")


for dz in (-6.4, -3.2, 0, 3.2, 6.4):
    probe(f"ranura z={22 + dz:.1f}", (-45, 2, 22 + dz), (1, 0, 0))
probe("usb", (-45, 2.6, 8.7), (1, 0, 0))
probe("boton", (45, -2, 22), (-1, 0, 0))
probe("ventana", (0, -45, 34), (0, 1, 0))
probe("pared llena (control)", (-45, 2, 45), (1, 0, 0))
