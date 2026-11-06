"""Medidas, volumen y piezas sueltas de un STL.

    blender --background --factory-startup --python mesh_info.py -- <archivo.stl>
"""
import sys

import bmesh
import bpy

src = sys.argv[sys.argv.index("--") + 1]
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.wm.stl_import(filepath=src)
o = [x for x in bpy.context.scene.objects if x.type == "MESH"][0]
vs = [v.co for v in o.data.vertices]
mn = [round(min(v[i] for v in vs), 1) for i in range(3)]
mx = [round(max(v[i] for v in vs), 1) for i in range(3)]
bm = bmesh.new()
bm.from_mesh(o.data)
bm.verts.ensure_lookup_table()
seen, islands = set(), []
for v in bm.verts:
    if v.index in seen:
        continue
    stack, count = [v], 0
    lo = list(v.co)
    hi = list(v.co)
    while stack:
        c = stack.pop()
        if c.index in seen:
            continue
        seen.add(c.index)
        count += 1
        for i in range(3):
            lo[i] = min(lo[i], c.co[i])
            hi[i] = max(hi[i], c.co[i])
        stack.extend(e.other_vert(c) for e in c.link_edges)
    islands.append((count, [round(x, 1) for x in lo], [round(x, 1) for x in hi]))
islands.sort(reverse=True)
print(f"INFO vertices={len(vs)} min={mn} max={mx} volumen={bm.calc_volume(signed=True):.0f} mm3")
print(f"INFO piezas sueltas={len(islands)}")
for c, lo, hi in islands[:8]:
    print(f"INFO   {c} vertices: {lo} .. {hi}")
