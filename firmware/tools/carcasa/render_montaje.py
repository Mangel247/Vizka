"""Vistas de montaje: la carcasa cortada con las piezas compradas en su sitio.

    blender --background --factory-startup --python render_montaje.py -- <carpeta_salida>

Lee los STL y `revision/posiciones.json` que deja build_case.py, y pinta las
piezas como bloques de color con sus medidas:

    amarillo  batería 603450            azul     cargador TP4056
    morado    amplificador MAX98357A    rojo     sensor táctil TTP223
    negro     pulsador 6x6              gris     piedrita del botón

Sirve para enseñar dónde va cada cosa; el encaje lo comprueba build_case.py.
"""
import json
import os
import sys

import bmesh
import bpy
from mathutils import Vector

OUT = os.path.abspath(sys.argv[sys.argv.index("--") + 1])
with open(os.path.join(OUT, "revision", "posiciones.json")) as f:
    P = json.load(f)

TTP223 = (15.0, 11.0, 1.6)   # placa supuesta, igual que en LEEME.md

bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene


def material(name, rgb):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    m.node_tree.nodes["Principled BSDF"].inputs["Base Color"].default_value = (*rgb, 1)
    return m


def paint(o, rgb):
    o.data.materials.clear()
    o.data.materials.append(material(o.name, rgb))
    return o


def load(name, rgb):
    bpy.ops.wm.stl_import(filepath=os.path.join(OUT, name))
    o = bpy.context.selected_objects[0]
    # El STL llega con cada triángulo suelto: sin soldar los vértices no es
    # un sólido cerrado y el corte booleano falla (no corta, o lo invierte).
    bm = bmesh.new()
    bm.from_mesh(o.data)
    bmesh.ops.remove_doubles(bm, verts=bm.verts, dist=0.001)
    bm.to_mesh(o.data)
    bm.free()
    return paint(o, rgb)


def box(name, lo, hi, rgb):
    bpy.ops.mesh.primitive_cube_add(size=1)
    o = bpy.context.active_object
    o.name = name
    o.scale = [hi[i] - lo[i] for i in range(3)]
    o.location = [(hi[i] + lo[i]) / 2 for i in range(3)]
    return paint(o, rgb)


def oriented(name, center, size, normal, rgb, cylinder=False):
    """Bloque (o cilindro) de `size` con su eje Z a lo largo de `normal`."""
    if cylinder:
        bpy.ops.mesh.primitive_cylinder_add(vertices=48, radius=0.5, depth=1)
    else:
        bpy.ops.mesh.primitive_cube_add(size=1)
    o = bpy.context.active_object
    o.name = name
    o.scale = size
    o.rotation_mode = "QUATERNION"
    o.rotation_quaternion = Vector((0, 0, 1)).rotation_difference(Vector(normal))
    o.location = center
    return paint(o, rgb)


def cut_away(obj, point, normal):
    """Quita lo que queda del lado de `normal` del plano. Un corte por plano
    y no un booleano: para enseñar el interior basta con dejarlo abierto, y el
    booleano fallaba con la malla importada."""
    bm = bmesh.new()
    bm.from_mesh(obj.data)
    geom = bm.verts[:] + bm.edges[:] + bm.faces[:]
    bmesh.ops.bisect_plane(bm, geom=geom, plane_co=point, plane_no=normal, clear_outer=True)
    bm.to_mesh(obj.data)
    bm.free()


ROCK = (0.55, 0.52, 0.48)
rock = load("carcasa_roca.stl", ROCK)
base = load("carcasa_base.stl", (0.45, 0.42, 0.38))

# ── Piezas ──────────────────────────────────────────────────────────────────
box("bateria", *P["bateria"], (0.85, 0.75, 0.15))
box("cargador", *P["cargador"], (0.15, 0.35, 0.85))
lo, hi = P["amplificador"]
box("amplificador", lo, hi, (0.45, 0.2, 0.6))
box("bornera", (hi[0] - 7.5, lo[1] + 4, hi[2]), (hi[0] - 0.5, hi[1] - 4, hi[2] + 6), (0.1, 0.5, 0.25))

t = P["tactil"]
n = Vector(t["normal"])
board_c = Vector(t["punto"]) - n * (t["pared"] + 0.6 + TTP223[2] / 2)   # pared + cinta
oriented("tactil", board_c, TTP223, n, (0.85, 0.15, 0.15))

b = P["boton"]
bn, bp = Vector(b["normal"]), Vector(b["punto"])
sw = b["pulsador"]
oriented("pulsador", bp - bn * (b["d_cuerpo"] + sw[2] / 2), (sw[0], sw[1], sw[2]), bn, (0.08, 0.08, 0.08))
oriented("vastago", bp - bn * (b["d_cuerpo"] - sw[3] / 2), (3.5, 3.5, sw[3]), bn, (0.08, 0.08, 0.08),
         cylinder=True)
piedra = load("carcasa_piedra_boton.stl", (0.75, 0.73, 0.70))
piedra.rotation_mode = "QUATERNION"
piedra.rotation_quaternion = Vector((0, 0, 1)).rotation_difference(bn)
piedra.location = bp

# ── Cámara y luz ────────────────────────────────────────────────────────────
bpy.ops.object.light_add(type="SUN", location=(50, -80, 120))
bpy.context.active_object.data.energy = 3.5
bpy.ops.object.light_add(type="SUN", location=(-80, 40, 60))
bpy.context.active_object.data.energy = 1.2
bpy.ops.object.camera_add()
cam = bpy.context.active_object
cam.data.type = "ORTHO"
scene.camera = cam
engines = [e.identifier for e in bpy.types.RenderSettings.bl_rna.properties["engine"].enum_items]
scene.render.engine = "BLENDER_EEVEE_NEXT" if "BLENDER_EEVEE_NEXT" in engines else "BLENDER_EEVEE"
scene.render.resolution_x = scene.render.resolution_y = 1000
scene.world = bpy.data.worlds.new("w")
scene.world.color = (0.8, 0.8, 0.8)


def shot(name, direction, target, scale):
    d = Vector(direction).normalized()
    cam.data.ortho_scale = scale
    cam.location = Vector(target) + d * 300
    cam.rotation_euler = (Vector(target) - cam.location).to_track_quat("-Z", "Y").to_euler()
    scene.render.filepath = os.path.join(OUT, name)
    bpy.ops.render.render(write_still=True)


# Sin la mitad derecha, desde la derecha: el frente queda a la izquierda.
cut_away(rock, (0, 0, 0), (1, 0, 0))
shot("montaje_lado.png", (1, -0.25, 0.25), (0, 0, 35), 100)

# Sin la mitad delantera (corta la cuna del botón por su centro), desde delante.
bpy.data.objects.remove(rock, do_unlink=True)
rock = load("carcasa_roca.stl", ROCK)
rock.data.materials[0].use_backface_culling = False
cut_away(rock, (0, bp.y, 0), (0, -1, 0))
shot("montaje_frente.png", (0.25, -1, 0.3), (0, 0, 35), 100)
print("listo")
