"""Construye la carcasa de Vizka a partir de la roca generada con Tripo AI.

Todo por script y en milímetros: cambia un parámetro y vuelve a ejecutar.

    blender --background --factory-startup --python build_case.py -- <modelo.obj> <carpeta_salida>

Salida (en <carpeta_salida>):
    carcasa_roca.stl          la roca hueca, con todos los huecos
    carcasa_base.stl          la tapa de abajo, con el mismo contorno
    carcasa_pletina.stl       sujeta la pantalla por detrás (2 tornillos M2)
    *.png                     vistas de revisión

Ejes: X a la derecha, -Y es el FRENTE, Z arriba; origen en el centro de la base.

Las medidas de las piezas son de catálogo (docs/conexiones-hardware.md y las
fichas de cada módulo). Antes de imprimir la carcasa entera conviene imprimir
la base y comprobar que todo encaja.
"""
import math
import os
import sys

import bmesh
import bpy
from mathutils import Vector
from mathutils.bvhtree import BVHTree

# ── Forma general ───────────────────────────────────────────────────────────
TARGET_WIDTH = 78.0        # ancho total de la losa
WALL = 2.4                 # pared de la roca
VOXEL = 0.45               # resolución del remallado (más fino = más lento)
SLAB_TOP = 0.075           # altura de la losa, en fracción del ancho
BASE_T = 1.2               # grosor de la tapa de abajo

# ── Pantalla GC9A01 (módulo de 7 pines) ─────────────────────────────────────
MOUTH_CX = 0.495           # centro de la boca de Tripo, fracción del ancho
WINDOW_Z = 34.0            # altura del centro de la ventana (mm)
SCREEN_WINDOW = 33.0       # diámetro libre (área activa 32,4)
CAVE_PLUG_D = 36.0         # tapón del túnel de la cueva
CAVE_RECESS = 3.0          # cuánto se hunde la pantalla respecto al borde
TFT_PCB_W = 38.0           # placa: ancho
TFT_ROUND = 38.0           # placa: zona redonda (alto)
TFT_TAB = 7.5              # placa: pestaña de los pines, por debajo
TFT_T = 3.2                # placa + cristal
FIT = 0.3                  # holgura por lado en los alojamientos
RETAINER_HOLE_X = 21.2     # tornillos de la pletina, a cada lado (la placa llega a 19,3)
RETAINER_LEN = 44.0        # a esa altura y profundidad el hueco mide 46 mm (x -23,5..+22,5)

# ── Sensor táctil TTP223 ────────────────────────────────────────────────────
TOUCH_PAD = (31.0, 18.0)   # rebaje: cabe el de 29 x 16, el de 24 x 24 no del todo
TOUCH_WALL = 1.5           # pared en esa zona: detecta a través de 1-2 mm
TOUCH_Z = 60.0             # altura del centro de la zona de caricia

# ── Altavoz (costado izquierdo) ─────────────────────────────────────────────
SPEAKER_Z = 22.0
SPEAKER_Y = 2.0
SLOT_LEN, SLOT_H, SLOT_GAP, SLOTS = 14.0, 1.6, 3.2, 5

# ── Batería y cargador ──────────────────────────────────────────────────────
# Tumbada (52 x 34) no cabe: el hueco mide ~52 en su parte más ancha y se
# estrecha en las esquinas. De pie contra la pared trasera, sí (comprobado
# con tools/carcasa/check_fit.py a 3, 12, 20, 30, 40, 47 y 53 mm de altura).
BAT = (34.0, 7.0, 52.0)    # 603450 de pie (la comprada): ancho X, fondo Y, alto Z;
                           # el fondo real es 6, +1 por hinchazón y la cinta
BAT_Y0 = 12.3              # cara delantera; la trasera en 19.3, 1.5 mm antes de la pared (que no es plana)
# El cargador va sobre un pedestal, para que el USB-C quede por encima de la
# losa y salga por la pared del costado izquierdo (por la losa quedaría
# hundido 12 mm y el cable no entraría).
TP4056 = (20.0, 15.0, 1.6)  # el compacto comprado (20 x 15, 5 de alto con el USB-C):
                           # largo X (conector a -X), ancho Y, grosor
TP_PEDESTAL = 4.3
TP_X0 = -23.5              # extremo del conector: justo en la cara interior de la pared
                           # izquierda (con 2 mm más se metía en ella)
TP_X1 = TP_X0 + TP4056[0]  # extremo opuesto; cambiar el largo de la placa no mueve el USB
TP_Y = 1.6                 # centro de la placa en Y
# Amplificador MAX98357A: tumbado sobre la base, a la derecha y delante,
# entre el poste delantero derecho y la cuna del botón (que empieza a ~13 mm
# de altura). Cerca del altavoz no cabe: ese costado lo ocupa el cargador.
MAX98357 = (17.8, 19.3, 8.0)   # placa 17.8 x 19.3; 8 de alto con la bornera
MAX_X0, MAX_Y0 = 0.5, -13.5
USB_HOLE = (12.5, 7.5)     # hueco exterior: cabe la funda del cable (Y, Z)

# ── Botón de comer: pulsador 12x12 con tapa redonda, costado derecho ────────
# La losa que asoma alrededor de la roca mide solo 4-8 mm y es irregular: no
# cabe un botón. Va en el costado, por encima de la batería. La tapa redonda
# del pulsador asoma por un agujero y es lo que se aprieta: ya no hay piedrita,
# cuna maciza ni portapulsador. Por dentro solo queda un asiento plano y fino
# alrededor del agujero, donde se pega el cuerpo del pulsador.
BTN_Y = -2.0               # con 4 chocaba con la batería a 20 mm
BTN_Z = 22.0
SWITCH = (12.0, 12.0, 3.6)   # cuerpo del pulsador 12x12x7,3 (sin el vástago)
SWITCH_LEGS_H = 3.5          # lo que bajan las patas por detrás del cuerpo
# Tapa: MEDIRLA con calibre antes de imprimir y corregir estas dos.
CAP_D = 12.0                 # diámetro de la tapa
CAP_TOP = 6.7                # de la cara del cuerpo a lo más alto de la tapa
CAP_H = 6.0                  # alto de la tapa (solo para las vistas)
CAP_PROTRUDE = 2.5           # lo que asoma la tapa fuera de la roca
CAP_HOLE_PLAY = 0.8          # holgura del agujero, en diámetro: que no roce
SEAT_D = CAP_TOP - CAP_PROTRUDE   # cara del asiento, medida desde la superficie
SEAT_W = 18.0                # asiento plano: cabe la diagonal del cuerpo (17)

# ── Base ────────────────────────────────────────────────────────────────────
# Una placa lisa y de grosor uniforme, con el contorno de la roca suavizado
# (su envolvente convexa) y un margen. La roca no cambia: la placa empieza en
# BASE_T, donde la roca termina, y crece hacia abajo.
BASE_PLATE = 3.0           # grosor de la placa
BASE_MARGIN = 1.0          # cuánto sobresale del contorno de la roca
BASE_BEVEL = 0.8           # chaflán del canto
SCREW_HEAD = (4.4, 1.6)    # avellanado por debajo: cabeza del M2 (Ø, hondo)
BAT_SLOT_H = 10.0          # altura de las paredes del alojamiento de la batería
BAT_SLOT_WALL = 1.6
TP_WALL = 1.4              # paredes de la cuna del cargador

# ── Tornillería ─────────────────────────────────────────────────────────────
SCREW_CLEAR = 2.4          # paso de un M2
SCREW_PILOT = 1.8          # agujero para que el M2 rosque en el plástico
# Los tornillos de la base van a postes dentro del hueco, medio embutidos en la
# pared. En el reborde exterior no: ahí la roca solo tiene 3-4 mm por encima de
# la base y el agujero guía la atravesaba y asomaba por arriba.
# Los traseros quedan a 0.8 mm del tope de la batería; los delanteros, por
# delante del cargador.
BASE_SCREWS = [(-21.0, -19.0), (21.0, -19.0), (-23.0, 14.0), (23.0, 14.0)]
BOSS_D, BOSS_H = 6.5, 10.0     # poste; el M2x8 agarra 6.8 mm en él
PILOT_DEPTH = 8.0

argv = sys.argv[sys.argv.index("--") + 1:]
SRC, OUT = argv[0], os.path.abspath(argv[1])   # absoluta: el render la toma relativa al .blend
os.makedirs(OUT, exist_ok=True)


def log(*a):
    print("[CARCASA]", *a, flush=True)


# ── Utilidades ──────────────────────────────────────────────────────────────
def apply_mods(obj):
    bpy.context.view_layer.objects.active = obj
    for m in list(obj.modifiers):
        bpy.ops.object.modifier_apply(modifier=m.name)


def boolean(target, cutter, op, keep=False):
    m = target.modifiers.new("bool", "BOOLEAN")
    m.operation = op
    m.solver = "MANIFOLD"
    m.object = cutter
    apply_mods(target)
    if not keep:
        bpy.data.objects.remove(cutter, do_unlink=True)


def dup(obj, name):
    o = obj.copy()
    o.data = obj.data.copy()
    o.name = name
    bpy.context.collection.objects.link(o)
    return o


def remesh(obj):
    r = obj.modifiers.new("remesh", "REMESH")
    r.mode = "VOXEL"
    r.voxel_size = VOXEL
    apply_mods(obj)


def box(name, mn, mx):
    """Caja alineada a los ejes, de esquina mn a esquina mx."""
    c = [(a + b) / 2 for a, b in zip(mn, mx)]
    bpy.ops.mesh.primitive_cube_add(location=c)
    o = bpy.context.active_object
    o.name = name
    o.scale = [(b - a) / 2 for a, b in zip(mn, mx)]
    bpy.ops.object.transform_apply(scale=True)
    return o


def oriented_box(name, center, size, normal):
    """Caja con su eje Z local a lo largo de `normal` (X local, horizontal)."""
    bpy.ops.mesh.primitive_cube_add()
    o = bpy.context.active_object
    o.name = name
    o.scale = (size[0] / 2, size[1] / 2, size[2] / 2)
    bpy.ops.object.transform_apply(scale=True)
    o.rotation_mode = "QUATERNION"
    o.rotation_quaternion = frame_quat(normal)
    o.location = center
    bpy.ops.object.transform_apply(location=True, rotation=True)
    return o


def frame_quat(normal):
    """Rotación que lleva Z local a `normal` y deja X local horizontal."""
    n = normal.normalized()
    x = Vector((0, 0, 1)).cross(n)
    if x.length < 1e-3:
        x = Vector((1, 0, 0))
    x.normalize()
    y = n.cross(x)
    from mathutils import Matrix
    return Matrix((x, y, n)).transposed().to_quaternion()


def cyl(name, center, d, length, axis="Z"):
    rot = {"Z": (0, 0, 0), "Y": (math.pi / 2, 0, 0), "X": (0, math.pi / 2, 0)}[axis]
    bpy.ops.mesh.primitive_cylinder_add(vertices=96, radius=d / 2, depth=length,
                                        location=center, rotation=rot)
    o = bpy.context.active_object
    o.name = name
    bpy.ops.object.transform_apply(rotation=True)
    return o


def bounds(obj):
    vs = [obj.matrix_world @ v.co for v in obj.data.vertices]
    mn = Vector((min(v.x for v in vs), min(v.y for v in vs), min(v.z for v in vs)))
    mx = Vector((max(v.x for v in vs), max(v.y for v in vs), max(v.z for v in vs)))
    return mn, mx


def ray(obj, origin, direction):
    bvh = BVHTree.FromObject(obj, bpy.context.evaluated_depsgraph_get())
    return bvh.ray_cast(Vector(origin), Vector(direction).normalized())


def health(obj):
    bm = bmesh.new()
    bm.from_mesh(obj.data)
    nm = sum(1 for e in bm.edges if not e.is_manifold)
    vol = bm.calc_volume(signed=False)
    bm.free()
    return nm, vol


def export(obj, name):
    bpy.ops.object.select_all(action="DESELECT")
    obj.select_set(True)
    bpy.context.view_layer.objects.active = obj
    bpy.ops.wm.stl_export(filepath=os.path.join(OUT, name), export_selected_objects=True)
    nm, vol = health(obj)
    mn, mx = bounds(obj)
    sz = mx - mn
    log(f"{name}: {sz.x:.1f} x {sz.y:.1f} x {sz.z:.1f} mm, {vol / 1000:.1f} cm3, "
        f"aristas abiertas={nm}")


# ── 1. Importar, escalar, cerrar ────────────────────────────────────────────
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.wm.obj_import(filepath=SRC)
rock = [o for o in bpy.context.scene.objects if o.type == "MESH"][0]
rock.name = "roca"
bpy.context.view_layer.objects.active = rock
rock.select_set(True)
bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
mn, mx = bounds(rock)
s = TARGET_WIDTH / (mx.x - mn.x)
rock.scale = (s, s, s)
bpy.ops.object.transform_apply(scale=True)
mn, mx = bounds(rock)
rock.location = (-(mn.x + mx.x) / 2, -(mn.y + mx.y) / 2, -mn.z)
bpy.ops.object.transform_apply(location=True)
mn, mx = bounds(rock)
size = mx - mn
remesh(rock)
log(f"roca: {size.x:.1f} x {size.y:.1f} x {size.z:.1f} mm")

slab_top = SLAB_TOP * TARGET_WIDTH
mouth_x = mn.x + MOUTH_CX * size.x

# ── 2. Tapar el túnel de la cueva ───────────────────────────────────────────
hits = []
for k in range(36):
    a = 2 * math.pi * k / 36
    h = ray(rock, (mouth_x + math.cos(a) * (CAVE_PLUG_D / 2 + 3), mn.y - 5,
                   WINDOW_Z + math.sin(a) * (CAVE_PLUG_D / 2 + 3)), (0, 1, 0))[0]
    if h:
        hits.append(h.y)
hits.sort()
plug_front = hits[len(hits) // 2] + CAVE_RECESS
# 28 mm: llega al interior sin salir por la espalda (con 50 asomaba un disco).
PLUG_LEN = 28.0
boolean(rock, cyl("tapon", (mouth_x, plug_front + PLUG_LEN / 2, WINDOW_Z), CAVE_PLUG_D, PLUG_LEN, "Y"),
        "UNION")
# Debajo del tapón seguía el suelo hundido de la cueva, y el alojamiento de la
# pestaña de pines de la pantalla lo atravesaba. Se rellena también.
boolean(rock, box("tapon_bajo", (mouth_x - TFT_PCB_W / 2 - 3, plug_front, slab_top),
                  (mouth_x + TFT_PCB_W / 2 + 3, plug_front + 20, WINDOW_Z)), "UNION")
remesh(rock)
solid = dup(rock, "maciza")   # la roca llena: límite para rellenos interiores
solid.hide_render = True
seat_y = plug_front + WALL            # cara interior plana: ahí apoya el cristal
log(f"pantalla: cristal apoyado en y={seat_y:.1f}, centro z={WINDOW_Z}")

# ── 3. Puntos de la superficie que hacen falta (antes de vaciar) ────────────
touch_hit, touch_n = ray(rock, (mouth_x, mn.y - 5, TOUCH_Z), (0, 1, 0))[:2]
spk_hit, spk_n = ray(rock, (mn.x - 5, SPEAKER_Y, SPEAKER_Z), (1, 0, 0))[:2]
btn_hit, btn_n = ray(rock, (mx.x + 5, BTN_Y, BTN_Z), (-1, 0, 0))[:2]
back_hit = ray(rock, (0, mx.y + 5, 14.5), (0, -1, 0))[0]

log(f"zona de caricia en z={touch_hit.z:.1f}, normal {tuple(round(c, 2) for c in touch_n)}")
log(f"altavoz en x={spk_hit.x:.1f}; boton en x={btn_hit.x:.1f}; pared trasera en y={back_hit.y:.1f}")

# ── 4. Vaciar ───────────────────────────────────────────────────────────────
inner = dup(rock, "interior")
d = inner.modifiers.new("dentro", "DISPLACE")
d.direction = "NORMAL"
d.mid_level = 0.0
d.strength = -WALL
apply_mods(inner)
remesh(inner)
boolean(inner, box("solo_arriba", (-200, -200, slab_top), (200, 200, 300)), "INTERSECT")
# El desplazamiento hacia dentro, en las aristas vivas de la piedra, puede
# dejar trozos del interior por fuera: se recorta con la roca maciza.
boolean(inner, solid, "INTERSECT", keep=True)

# Marco plano de la pantalla: rellena, dentro del hueco, lo que hay entre la
# pared irregular y el plano de apoyo, para que la placa asiente bien.
frame_z0 = WINDOW_Z - TFT_ROUND / 2 - TFT_TAB - 4
frame_z1 = WINDOW_Z + TFT_ROUND / 2 + 5
frame = box("marco", (mouth_x - 28, seat_y - 10, frame_z0), (mouth_x + 28, seat_y + TFT_T + 0.2, frame_z1))
boolean(frame, inner, "INTERSECT", keep=True)

# Punto y normal del botón de comer (su asiento se hace en el paso 9).
bn = Vector(btn_n).normalized()
bp = Vector(btn_hit)

# Base del hueco por debajo: la huella del interior, bajada hasta la tapa.
access = dup(inner, "acceso")
access.location.z -= 8
bpy.context.view_layer.objects.active = access
bpy.ops.object.transform_apply(location=True)
boolean(access, box("franja", (-200, -200, BASE_T - 0.01), (200, 200, slab_top + 0.6)), "INTERSECT")

boolean(rock, inner, "DIFFERENCE")
boolean(rock, frame, "UNION")
boolean(rock, access, "DIFFERENCE")

# ── 5. Pantalla ─────────────────────────────────────────────────────────────
boolean(rock, cyl("ventana", (mouth_x, seat_y - 4, WINDOW_Z), SCREEN_WINDOW, 9, "Y"), "DIFFERENCE")
pz0 = WINDOW_Z - TFT_ROUND / 2 - TFT_TAB - FIT
pz1 = WINDOW_Z + TFT_ROUND / 2 + FIT
boolean(rock, box("placa", (mouth_x - TFT_PCB_W / 2 - FIT, seat_y, pz0),
                  (mouth_x + TFT_PCB_W / 2 + FIT, seat_y + TFT_T + 5, pz1)), "DIFFERENCE")
for sx in (-1, 1):
    boolean(rock, cyl("guia", (mouth_x + sx * RETAINER_HOLE_X, seat_y + TFT_T - 3, WINDOW_Z),
                      SCREW_PILOT, 6.5, "Y"), "DIFFERENCE")

# ── 6. Zona de caricia (TTP223) ─────────────────────────────────────────────
# La frente de la roca es demasiado curva para aplanarla sin que se note. El
# exterior no se toca: por dentro, en la zona del sensor, se rebaja todo lo
# que esté a más de TOUCH_WALL de la superficie. La pared sigue la curva con
# TOUCH_WALL exactos; el sensor se pega con cinta de espuma, que salva la
# curvatura.
n = Vector(touch_n).normalized()
skin = dup(solid, "piel_tactil")
d2 = skin.modifiers.new("dentro", "DISPLACE")
d2.direction = "NORMAL"
d2.mid_level = 0.0
d2.strength = -TOUCH_WALL
apply_mods(skin)
remesh(skin)
prism = oriented_box("prisma_tactil", Vector(touch_hit) - n * 6, (TOUCH_PAD[0], TOUCH_PAD[1], 22), n)
boolean(prism, skin, "INTERSECT")
boolean(rock, prism, "DIFFERENCE")

# ── 7. Altavoz: ranuras horizontales, como grietas ──────────────────────────
n = Vector(spk_n).normalized()
up = frame_quat(n) @ Vector((0, 1, 0))
for i in range(SLOTS):
    off = (i - (SLOTS - 1) / 2) * SLOT_GAP
    boolean(rock, oriented_box(f"ranura{i}", Vector(spk_hit) + up * off,
                               (SLOT_LEN, SLOT_H, 12), n), "DIFFERENCE")

# ── 8. USB-C del cargador, por el costado izquierdo ─────────────────────────
usb_z = BASE_T + TP_PEDESTAL + TP4056[2] + 1.6      # centro del conector
usb_x = TP_X1 - TP4056[0]
boolean(rock, box("usb", (mn.x - 5, TP_Y - USB_HOLE[0] / 2, usb_z - USB_HOLE[1] / 2),
                  (usb_x + 1.0, TP_Y + USB_HOLE[0] / 2, usb_z + USB_HOLE[1] / 2)), "DIFFERENCE")
log(f"USB-C: centro z={usb_z:.1f}, placa de x={usb_x:.1f} a {TP_X1:.1f}")

# ── 9. Botón de comer ───────────────────────────────────────────────────────
# A lo largo de la normal, hacia dentro (d = distancia desde la superficie):
#   -CAP_PROTRUDE ..          lo alto de la tapa, fuera de la roca
#   0 .. SEAT_D               agujero de la tapa, a través de la pared
#   SEAT_D                    cara del asiento: ahí apoya el cuerpo
#   SEAT_D .. +cuerpo+patas   libre, para el cuerpo, las patas y los cables
q = frame_quat(bn)


def along(name, d0, d1, w, h=None, round_=False):
    c = bp - bn * ((d0 + d1) / 2)
    if round_:
        o = cyl(name, (0, 0, 0), w, d1 - d0)
        o.rotation_mode = "QUATERNION"
        o.rotation_quaternion = q
        o.location = c
        bpy.context.view_layer.objects.active = o
        bpy.ops.object.transform_apply(location=True, rotation=True)
        return o
    return oriented_box(name, c, (w, h if h else w, d1 - d0), bn)


# Asiento: la pared se rellena hasta SEAT_D (solo dentro de la roca maciza, así
# que por fuera no cambia nada) y lo que pase de SEAT_D se rebaja: la cara
# queda plana y a la profundidad exacta aunque la pared sea irregular.
seat = along("asiento", -6, SEAT_D, SEAT_W, round_=True)
boolean(seat, solid, "INTERSECT", keep=True)
boolean(rock, seat, "UNION")
boolean(rock, along("libre_pulsador", SEAT_D, SEAT_D + SWITCH[2] + SWITCH_LEGS_H + 2, SEAT_W,
                    round_=True), "DIFFERENCE")
boolean(rock, along("agujero_tapa", -6, SEAT_D + 0.5, CAP_D + CAP_HOLE_PLAY, round_=True), "DIFFERENCE")
log(f"pulsador: asiento a {SEAT_D:.1f} mm de la superficie; la tapa asoma {CAP_PROTRUDE:.1f} mm "
    f"por un agujero de {CAP_D + CAP_HOLE_PLAY:.1f} mm")

# ── 10. Separar la base ─────────────────────────────────────────────────────
# Huella de la roca antes de quitarle la franja de abajo: de ahí sale el
# contorno de la placa.
foot = [(v.co.x, v.co.y) for v in rock.data.vertices if v.co.z < BASE_T + 0.6]
boolean(rock, box("quitar_abajo", (-200, -200, -10), (200, 200, BASE_T)), "DIFFERENCE")
for (x, y) in BASE_SCREWS:
    poste = cyl("poste", (x, y, BASE_T + BOSS_H / 2 - 0.01), BOSS_D, BOSS_H)
    boolean(poste, solid, "INTERSECT", keep=True)
    boolean(rock, poste, "UNION")
    boolean(rock, cyl("rosca", (x, y, BASE_T + PILOT_DEPTH / 2 - 0.5), SCREW_PILOT, PILOT_DEPTH + 1), "DIFFERENCE")


def hull2d(pts):
    """Envolvente convexa (cadena monótona de Andrew)."""
    pts = sorted(set((round(x, 3), round(y, 3)) for x, y in pts))
    def half(seq):
        out = []
        for p in seq:
            while len(out) >= 2 and ((out[-1][0] - out[-2][0]) * (p[1] - out[-2][1]) -
                                     (out[-1][1] - out[-2][1]) * (p[0] - out[-2][0])) <= 0:
                out.pop()
            out.append(p)
        return out
    lo, hi = half(pts), half(reversed(pts))
    return lo[:-1] + hi[:-1]


# Contorno: la envolvente con un margen redondeado (cada vértice se cambia por
# un círculo y se vuelve a envolver).
ring = [(x + BASE_MARGIN * math.cos(a), y + BASE_MARGIN * math.sin(a))
        for x, y in hull2d(foot) for a in [i * math.tau / 12 for i in range(12)]]
outline = hull2d(ring)
bm = bmesh.new()
z0 = BASE_T - BASE_PLATE
bottom = [bm.verts.new((x, y, z0)) for x, y in outline]
top = [bm.verts.new((x, y, BASE_T)) for x, y in outline]
bm.faces.new(list(reversed(bottom)))
bm.faces.new(top)
for i in range(len(outline)):
    j = (i + 1) % len(outline)
    bm.faces.new((bottom[i], bottom[j], top[j], top[i]))
mesh = bpy.data.meshes.new("base")
bm.to_mesh(mesh)
bm.free()
base = bpy.data.objects.new("base", mesh)
bpy.context.collection.objects.link(base)
bev = base.modifiers.new("chaflan", "BEVEL")
bev.width = BASE_BEVEL
bev.segments = 2
bev.limit_method = "ANGLE"
bev.angle_limit = math.radians(60)
apply_mods(base)

for (x, y) in BASE_SCREWS:
    boolean(base, cyl("paso", (x, y, BASE_T - BASE_PLATE / 2), SCREW_CLEAR, BASE_PLATE + 2), "DIFFERENCE")
    boolean(base, cyl("cabeza", (x, y, z0 + SCREW_HEAD[1] / 2 - 0.5), SCREW_HEAD[0], SCREW_HEAD[1] + 1),
            "DIFFERENCE")

# Alojamiento de la batería: una caja abierta por arriba, ajustada a ella.
bx0, bx1 = -BAT[0] / 2 - 0.3, BAT[0] / 2 + 0.3
by0, by1 = BAT_Y0 - 0.2, BAT_Y0 + BAT[1] + 0.2
w = BAT_SLOT_WALL
slot = box("aloj_bateria", (bx0 - w, by0 - w, BASE_T - 0.01), (bx1 + w, by1 + w, BASE_T + BAT_SLOT_H))
boolean(slot, box("hueco_bateria", (bx0, by0, BASE_T), (bx1, by1, BASE_T + BAT_SLOT_H + 1)), "DIFFERENCE")
boolean(base, slot, "UNION")

# Cuna del cargador: la placa encaja en un rebaje con paredes por tres lados;
# por el cuarto asoma el USB-C hacia la pared. Debajo de la placa, hueco para
# las patas del conector y lo que lleve soldado por detrás: apoya en un reborde.
tx0, tx1 = TP_X0, TP_X1 + 0.2
ty0, ty1 = TP_Y - TP4056[1] / 2 - 0.2, TP_Y + TP4056[1] / 2 + 0.2
seat = BASE_T + TP_PEDESTAL                       # donde apoya la placa
crib = box("cuna_cargador", (tx0 + 0.5, ty0 - TP_WALL, BASE_T - 0.01),
           (tx1 + TP_WALL, ty1 + TP_WALL, seat + TP4056[2]))
boolean(crib, box("rebaje", (tx0 - 1, ty0, seat), (tx1, ty1, seat + 5)), "DIFFERENCE")
boolean(crib, box("bajo_placa", (tx0 - 1, ty0 + 1.5, seat - 2), (tx1 - 2, ty1 - 1.5, seat + 1)), "DIFFERENCE")
boolean(base, crib, "UNION")

# ── 11. Piezas sueltas ──────────────────────────────────────────────────────
# Pletina: aprieta la placa de la pantalla contra el marco.
ret = box("pletina", (-RETAINER_LEN / 2, -2, -4), (RETAINER_LEN / 2, 2, 4))
for sx in (-1, 1):
    boolean(ret, cyl("p", (sx * RETAINER_HOLE_X, 0, 0), SCREW_CLEAR, 10, "Y"), "DIFFERENCE")

# Tapa del pulsador: viene con él; aquí solo sirve para las vistas.
cap = along("tapa", SEAT_D - CAP_TOP, SEAT_D - CAP_TOP + CAP_H, CAP_D, round_=True)

# ── 11b. Comprobar que las piezas sueltas caben en su sitio ─────────────────
def fits(part, where, label):
    """Volumen de `part`, colocada en `where`, que queda fuera del hueco."""
    probe = dup(part, "prueba_" + label)
    probe.location = probe.location + Vector(where)
    bpy.context.view_layer.objects.active = probe
    bpy.ops.object.transform_apply(location=True)
    hollow = dup(solid, "hueco_" + label)
    boolean(hollow, dup(rock, "pared_" + label), "DIFFERENCE")
    boolean(probe, hollow, "DIFFERENCE")
    _, outside = health(probe) if len(probe.data.vertices) else (0, 0.0)
    if outside >= 1.0:
        a, b = bounds(probe)
        log(f"  {label}: lo que se sale va de x={a.x:.1f}..{b.x:.1f} y={a.y:.1f}..{b.y:.1f} z={a.z:.1f}..{b.z:.1f}")
    bpy.data.objects.remove(probe, do_unlink=True)
    log(f"comprobacion {label}: {'cabe' if outside < 1.0 else f'SE SALE ({outside:.0f} mm3)'}")


# El hueco interior, para revisar encajes aparte sin regenerar todo.
cav = dup(solid, "hueco")
cav.hide_render = False
boolean(cav, dup(rock, "pared"), "DIFFERENCE")
os.makedirs(os.path.join(OUT, "revision"), exist_ok=True)
bpy.ops.object.select_all(action="DESELECT")
cav.select_set(True)
bpy.ops.wm.stl_export(filepath=os.path.join(OUT, "revision", "hueco.stl"), export_selected_objects=True)
bpy.data.objects.remove(cav, do_unlink=True)
log(f"revision: seat_y={seat_y:.2f} mouth_x={mouth_x:.2f} window_z={WINDOW_Z}")

# Dónde quedó cada pieza comprada, para render_montaje.py: varias dependen de
# la forma de la roca (rayos) y no se pueden copiar como constantes.
import json
with open(os.path.join(OUT, "revision", "posiciones.json"), "w") as f:
    json.dump({
        "base_t": BASE_T,
        "bateria": [[-BAT[0] / 2, BAT_Y0, BASE_T], [BAT[0] / 2, BAT_Y0 + BAT[1], BASE_T + BAT[2]]],
        "cargador": [[TP_X0, TP_Y - TP4056[1] / 2, BASE_T + TP_PEDESTAL],
                     [TP_X1, TP_Y + TP4056[1] / 2, BASE_T + TP_PEDESTAL + 5.0]],
        "amplificador": [[MAX_X0, MAX_Y0, BASE_T], [MAX_X0 + MAX98357[0], MAX_Y0 + MAX98357[1], BASE_T + 1.6]],
        "tactil": {"punto": list(touch_hit), "normal": list(Vector(touch_n).normalized()),
                   "pared": TOUCH_WALL},
        "boton": {"punto": list(bp), "normal": list(bn), "d_cuerpo": SEAT_D, "pulsador": list(SWITCH),
                  "tapa": [CAP_D, CAP_H, CAP_TOP]},
        "altavoz": {"punto": list(spk_hit), "normal": list(Vector(spk_n).normalized())},
    }, f, indent=1)

fits(ret, (mouth_x, seat_y + TFT_T + 2.2, WINDOW_Z), "pletina")
# Lo que la base mete dentro de la roca (alojamientos) tiene que caber.
inside_base = dup(base, "base_dentro")
boolean(inside_base, box("sobre_base", (-200, -200, BASE_T + 0.05), (200, 200, 300)), "INTERSECT")
fits(inside_base, (0, 0, 0), "alojamientos de la base")
# El pulsador, apoyado en su asiento, con las patas por detrás.
fits(along("cuerpo_pulsador", SEAT_D + 0.05, SEAT_D + SWITCH[2] + SWITCH_LEGS_H, SWITCH[0], SWITCH[1]),
     (0, 0, 0), "pulsador")
fits(box("bateria", (-BAT[0] / 2, BAT_Y0, BASE_T + 0.1), (BAT[0] / 2, BAT_Y0 + BAT[1], BASE_T + BAT[2])),
     (0, 0, 0), "bateria")
fits(box("amplificador", (MAX_X0, MAX_Y0, BASE_T + 0.1),
         (MAX_X0 + MAX98357[0], MAX_Y0 + MAX98357[1], BASE_T + MAX98357[2])), (0, 0, 0), "amplificador")
fits(box("cargador", (TP_X1 - TP4056[0], TP_Y - TP4056[1] / 2, BASE_T + TP_PEDESTAL),
         (TP_X1, TP_Y + TP4056[1] / 2, BASE_T + TP_PEDESTAL + TP4056[2] + 3.2)), (0, 0, 0), "cargador")

# ── 12. Exportar y revisar ──────────────────────────────────────────────────
export(rock, "carcasa_roca.stl")
export(base, "carcasa_base.stl")
export(ret, "carcasa_pletina.stl")
nm, vol = health(rock)
nb, vb = health(base)
log(f"PLA aprox. (40 % de relleno): {((vol + vb) / 1000) * 1.24 * 0.45:.0f} g")

scene = bpy.context.scene
scene.render.engine = "BLENDER_WORKBENCH"
scene.display.shading.light = "STUDIO"
scene.display.shading.color_type = "SINGLE"
scene.display.shading.single_color = (0.78, 0.72, 0.62)
scene.display.shading.show_cavity = True
scene.render.resolution_x = scene.render.resolution_y = 1000
scene.world = bpy.data.worlds.new("w")
scene.world.color = (1, 1, 1)
cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam"))
cam.data.type = "ORTHO"
scene.collection.objects.link(cam)
scene.camera = cam
ret.location = (mouth_x, seat_y + TFT_T + 2, WINDOW_Z)


def shot(name, direction, target, scale, show):
    """Solo se ven los objetos de `show`: la escena guarda copias de trabajo
    (la roca maciza, por ejemplo) que taparían los huecos."""
    for o in scene.objects:
        if o.type == "MESH":
            o.hide_render = o not in show
    dvec = Vector(direction).normalized()
    cam.data.ortho_scale = scale
    cam.location = Vector(target) + dvec * 300
    cam.rotation_euler = (Vector(target) - cam.location).to_track_quat("-Z", "Y").to_euler()
    scene.render.filepath = os.path.join(OUT, name)
    bpy.ops.render.render(write_still=True)


c = (0, 0, size.z / 2)
todo = (rock, base, cap)
shot("v3_frente.png", (0, -1, 0.15), c, 110, todo)
shot("v3_tres_cuartos.png", (0.9, -1, 0.5), c, 110, todo)
shot("v3_detras.png", (-0.5, 1, 0.3), c, 110, todo)
shot("v3_lado_boton.png", (1, 0, 0.1), c, 110, todo)
shot("v3_lado_altavoz_usb.png", (-1, 0, 0.1), c, 110, todo)

# Despiece: la base bajada y vista desde abajo.
base.location.z -= 25
shot("v3_despiece.png", (0.8, -1, -0.45), (0, 0, size.z / 2 - 12), 140, (rock, base))
base.location.z += 25

# Cortes por la mitad, con la pletina en su sitio.
half = dup(rock, "mitad")
boolean(half, box("corte", (mouth_x, -200, -50), (300, 200, 300)), "DIFFERENCE")
shot("v3_corte_lado.png", (1, 0, 0.05), c, 110, (half, base, ret))
half2 = dup(rock, "mitad2")
boolean(half2, box("corte2", (-200, -200, WINDOW_Z), (200, 200, 300)), "DIFFERENCE")
shot("v3_corte_planta.png", (0, -0.01, 1), (0, 0, 0), 110, (half2, base))
log("listo")
