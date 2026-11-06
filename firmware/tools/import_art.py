#!/usr/bin/env python3
"""Importa el arte de la vizcacha -> firmware/include/sprites_art.h

Entrada: firmware/assets/art/{huevo,cria,joven,adulto,sabio,fondo}.png
  Imágenes cuadradas en estilo pixel art (generadas o dibujadas), con el
  personaje de cuerpo entero sobre fondo VERDE liso (#00FF00) y cara neutra.

Salida:
  include/sprites_art.h       sprites indexados de 72x72, paleta por etapa,
                              caras de las ocho expresiones y fondo 80x80
  tools/preview_art.png       las cinco etapas tal como se ven en la pantalla
  tools/preview_art_caras.png todas las expresiones, ampliadas

Solo lo usa la pantalla GC9A01. La OLED sigue con sprites.h (monocromo).

Por qué 72x72: el "píxel" de las imágenes fuente mide ~17 px de 1254, es
decir, el dibujo original es de unos 72 píxeles lógicos. Convertir a esa
rejilla aprovecha cada píxel dibujado sin inventar ni perder detalle. A x2
ocupa en pantalla lo mismo que los sprites anteriores de 48 a x3.

Las EXPRESIONES no vienen en los dibujos (todos tienen cara neutra). Se
generan aquí: se localizan ojos, nariz y boca de cada etapa, se borran con el
color de alrededor y se redibujan. Así las ocho caras encajan píxel a píxel
con el estilo de cada etapa, cosa que un generador de imágenes no consigue
entre imágenes distintas.

Uso:  python import_art.py
"""
import os

import numpy as np
from PIL import Image, ImageDraw, ImageEnhance

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "..", "assets", "art")
DST = os.path.join(HERE, "..", "include", "sprites_art.h")
PREV_SCREEN = os.path.join(HERE, "preview_art.png")
PREV_FACES = os.path.join(HERE, "preview_art_caras.png")

STAGES = ["huevo", "cria", "joven", "adulto", "sabio"]
LABELS = ["Huevo", "Cria", "Joven", "Adulto", "Sabio"]
N = 72              # rejilla del sprite
BG_N = 80           # rejilla del fondo: 80 x 3 = 240, la pantalla exacta
BG_DIM = 0.62       # fondo oscurecido para que la mascota destaque
PAL_SIZE = 32       # entradas por paleta (0 = transparente)

# Orden de las caras: el de los estados del protocolo, más el parpadeo de idle
# y las dos de comer (boca abierta y masticando), que alterna la animación.
EXPRS = ["idle", "happy", "worried", "sad", "excited", "level_up", "sleepy",
         "disconnected", "idle_blink", "eat_open", "eat_chew"]

# ── Manojo de ichu ──────────────────────────────────────────────────────────
# La comida: paja de la puna. Sale de la comisura de la boca hacia la derecha,
# atado por el extremo que entra en la boca y abierto en abanico por el otro.
# Al masticar, el manojo se desplaza hacia la boca y se recorta en ella: parece
# que se lo va sorbiendo, que es lo que hace que se lea como «comer».
# Con contorno oscuro: la primera versión, sin él y de 16x7, se confundía con
# el hocico claro y apenas se leía a la distancia de un escritorio.
ICHU_W, ICHU_H = 20, 11
ICHU_ANCHOR_Y = 5            # fila del atado: va a la altura de la boca
ICHU_PAL = [
    (128, 92, 40),    # 1 atado / base, pardo
    (206, 166, 74),   # 2 paja
    (240, 212, 118),  # 3 paja clara, al sol
    (156, 168, 78),   # 4 punta verdosa: ichu tierno
    (62, 40, 18),     # 5 contorno: lo separa del pelaje y del fondo
]
# Cada hoja: del atado (x0, y0) a la punta (x1, y1).
ICHU_BLADES = [((0, 5), (16, 1)), ((0, 5), (18, 3)), ((0, 5), (18, 7)),
               ((0, 5), (15, 9)), ((1, 5), (18, 5))]

# Colores que las expresiones necesitan y los dibujos no traen. Se añaden al
# final de la paleta de cada etapa.
EXTRA = {
    "black": (0, 0, 0),
    "white": (252, 250, 245),
    "tear":  (110, 175, 235),
    "gold":  (245, 200, 60),
    "mouth": (110, 35, 45),
}


# ── Conversión ──────────────────────────────────────────────────────────────
def is_green(px):
    r, g, b = (px[..., i].astype(int) for i in range(3))
    return (g > 150) & (g - r > 60) & (g - b > 60)


def to_cells(path, n, chroma=True):
    """Reduce la imagen a n x n píxeles lógicos: mediana de cada celda,
    ignorando su borde, donde caen las mezclas del reescalado de la IA."""
    a = np.asarray(Image.open(path).convert("RGB"))
    c = a.shape[0] / n
    out = np.zeros((n, n, 3), np.uint8)
    alpha = np.zeros((n, n), bool)
    for gy in range(n):
        for gx in range(n):
            y0, y1 = int(gy * c + c * 0.2), int((gy + 1) * c - c * 0.2)
            x0, x1 = int(gx * c + c * 0.2), int((gx + 1) * c - c * 0.2)
            cell = a[y0:y1, x0:x1].reshape(-1, 3)
            if chroma:
                g = is_green(cell[None])[0]
                if g.mean() > 0.5:
                    continue
                cell = cell[~g]
            alpha[gy, gx] = True
            out[gy, gx] = np.median(cell, axis=0)
    return out, alpha


def pick_palette(cols, maxn, thr):
    """Paleta por colores DISTINTOS, no por frecuencia: así sobreviven la
    nariz rosa o el brillo del ojo aunque ocupen dos píxeles. Con la de
    frecuencia (median cut) se perdían."""
    q = (cols // 6) * 6
    uniq, cnt = np.unique(q.reshape(-1, 3), axis=0, return_counts=True)
    pal = []
    for i in np.argsort(-cnt):
        if cnt[i] < 2:
            continue
        c = uniq[i].astype(int)
        if all(np.linalg.norm(c - p) > thr for p in pal):
            pal.append(c)
        if len(pal) >= maxn:
            break
    return [tuple(int(v) for v in p) for p in pal]


def quantize(img, alpha, pal):
    arr = np.array(pal, int)
    idx = np.zeros(alpha.shape, np.uint8)
    for y, x in zip(*np.where(alpha)):
        idx[y, x] = 1 + int(np.argmin(np.linalg.norm(arr - img[y, x].astype(int), axis=1)))
    return idx


def lum(c):
    return 0.3 * c[0] + 0.59 * c[1] + 0.11 * c[2]


def components(mask):
    h, w = mask.shape
    seen = np.zeros_like(mask)
    comps = []
    for y in range(h):
        for x in range(w):
            if mask[y, x] and not seen[y, x]:
                stack, pts = [(y, x)], []
                seen[y, x] = True
                while stack:
                    cy, cx = stack.pop()
                    pts.append((cy, cx))
                    for dy in (-1, 0, 1):
                        for dx in (-1, 0, 1):
                            ny, nx = cy + dy, cx + dx
                            if 0 <= ny < h and 0 <= nx < w and mask[ny, nx] and not seen[ny, nx]:
                                seen[ny, nx] = True
                                stack.append((ny, nx))
                comps.append(pts)
    return comps


def bbox(pts):
    ys = [p[0] for p in pts]
    xs = [p[1] for p in pts]
    return min(xs), min(ys), max(xs), max(ys)


# ── Detección de la cara ────────────────────────────────────────────────────
def find_face(idx, pal):
    """Ojos, nariz y color del hocico. None si no hay cara (el huevo)."""
    h, w = idx.shape
    col = lambda y, x: pal[idx[y, x] - 1]
    black = np.zeros(idx.shape, bool)
    for y, x in zip(*np.where(idx > 0)):
        black[y, x] = lum(col(y, x)) < 50

    # Ojos: manchas negras pequeñas que NO tocan el exterior (así se
    # distinguen del contorno, que también es negro).
    cands = []
    for comp in components(black):
        if not 3 <= len(comp) <= 30:
            continue
        x0, y0, x1, y1 = bbox(comp)
        if x1 - x0 > 5 or y1 - y0 > 6 or y0 > h * 0.6:
            continue
        touches = any(idx[cy + dy, cx + dx] == 0
                      for cy, cx in comp for dy, dx in ((1, 0), (-1, 0), (0, 1), (0, -1))
                      if 0 <= cy + dy < h and 0 <= cx + dx < w)
        if not touches:
            cands.append((x0, y0, x1, y1, len(comp)))
    best = None
    for i in range(len(cands)):
        for j in range(len(cands)):
            a, b = cands[i], cands[j]
            if a[0] >= b[0] or abs(a[1] - b[1]) > 2 or not 5 <= b[0] - a[2] <= 20:
                continue
            score = a[4] + b[4]
            if best is None or score > best[0]:
                best = (score, a, b)
    if best is None:
        return None
    le, re = best[1][:4], best[2][:4]

    # Nariz: mancha rosa entre los ojos, justo debajo.
    mid = (le[2] + re[0]) / 2
    pink = np.zeros(idx.shape, bool)
    for y in range(max(le[3], re[3]) + 1, min(h, max(le[3], re[3]) + 12)):
        for x in range(le[0], re[2] + 1):
            if idx[y, x]:
                r, g, b = col(y, x)
                # lum > 115: el surco bajo la nariz también es rojizo pero más
                # oscuro. Si cuenta como nariz, la boca se dibuja cuatro filas
                # más abajo, encima de la mandíbula.
                #
                # b >= g - 5: el pelaje tostado también es rojizo (r >> g),
                # pero tiene mucho menos azul que verde; el rosa tiene más o
                # menos el mismo. Sin esto, en el adulto la nariz se fundía con
                # la mejilla.
                pink[y, x] = (r > g + 35 and b >= g - 5 and
                              115 < lum((r, g, b)) < 215)
    noses = [bbox(c) for c in components(pink) if len(c) >= 2]
    if not noses:
        return None
    nose = min(noses, key=lambda b: abs((b[0] + b[2]) / 2 - mid) + 0.3 * b[1])

    # Hocico: el color claro dominante debajo de la nariz.
    cx = (nose[0] + nose[2]) // 2
    counts = {}
    for y in range(nose[3] + 1, min(h, nose[3] + 6)):
        for x in range(cx - 4, cx + 5):
            if idx[y, x] and lum(col(y, x)) > 185:
                counts[idx[y, x]] = counts.get(idx[y, x], 0) + 1
    muzzle = max(counts, key=counts.get) if counts else None
    return {"le": le, "re": re, "nose": nose, "muzzle": muzzle}


def ring_color(idx, pal, box):
    """Color de pelaje alrededor de un ojo, para taparlo."""
    x0, y0, x1, y1 = box
    counts = {}
    for y in range(y0 - 1, y1 + 2):
        for x in range(x0 - 1, x1 + 2):
            if x0 <= x <= x1 and y0 <= y <= y1:
                continue
            v = idx[y, x]
            if v and 60 < lum(pal[v - 1]) < 235:
                counts[v] = counts.get(v, 0) + 1
    return max(counts, key=counts.get)


# ── Dibujo de las expresiones ───────────────────────────────────────────────
def make_faces(base, pal, face, ex):
    """Genera los nueve fotogramas de cara a partir del sprite neutro.

    Cada ojo y la boca se tratan como piezas: se borran con el color de
    alrededor y se redibujan. Las formas dependen del tamaño del ojo de cada
    etapa (3 o 4 píxeles), así que la cara de la cría y la del sabio salen
    coherentes con su propio dibujo.
    """
    le, re, nose = face["le"], face["re"], face["nose"]
    furL, furR = ring_color(base, pal, le), ring_color(base, pal, re)
    muzzle = face["muzzle"]
    pinks = [i + 1 for i, c in enumerate(pal[:len(pal) - len(EXTRA)])
             if c[0] > c[1] + 35 and c[0] > c[2] + 15]
    blush = pinks[0] if pinks else ex["tear"]
    ncx = (nose[0] + nose[2]) // 2
    my = nose[3] + 1                          # primera fila bajo la nariz

    def put(g, y, x, v):
        if 0 <= y < N and 0 <= x < N:
            g[y, x] = v

    def clear_eye(g, box, fur):
        x0, y0, x1, y1 = box
        g[y0:y1 + 1, x0:x1 + 1] = fur
        # Algunos ojos (el joven) llevan un reborde marrón oscuro que no es
        # negro puro y queda fuera de la mancha detectada: sin esto, al cerrar
        # los ojos quedaban restos alrededor.
        for y in range(y0 - 1, y1 + 2):
            for x in range(x0 - 1, x1 + 2):
                v = g[y, x]
                if v and 50 <= lum(pal[v - 1]) < 115:
                    g[y, x] = fur

    def eye_line(g, box, drop=0):
        x0, y0, x1, y1 = box
        y = min(y1, y0 + (y1 - y0 + 1) // 2 + drop)
        for x in range(x0, x1 + 1):
            put(g, y, x, ex["black"])

    def eye_arc(g, box):            # ^ ^ contenta
        x0, y0, x1, y1 = box
        t = y0 + (y1 - y0) // 2
        for x in range(x0 + 1, x1):
            put(g, t, x, ex["black"])
        put(g, t + 1, x0, ex["black"])
        put(g, t + 1, x1, ex["black"])

    def eye_x(g, box):              # x x desconectada
        x0, y0, x1, y1 = box
        cx, cy = (x0 + x1) // 2, (y0 + y1) // 2
        for d in (-1, 0, 1):
            put(g, cy + d, cx + d, ex["black"])
            put(g, cy + d, cx - d, ex["black"])

    def eye_star(g, box):           # estrella con núcleo dorado: subida de nivel
        x0, y0, x1, y1 = box
        cx, cy = (x0 + x1) // 2, (y0 + y1) // 2
        for dy, dx in ((-1, 0), (1, 0), (0, -1), (0, 1)):
            put(g, cy + dy, cx + dx, ex["black"])
        put(g, cy, cx, ex["gold"])

    # Extensión del hocico claro bajo la nariz. La boca solo se borra DENTRO
    # de él: la primera versión borraba un rectángulo fijo y se comía el
    # pelaje del pecho, dejando un bloque blanco.
    lights = [(y, x) for y in range(my, min(N, my + 9))
              for x in range(ncx - 7, ncx + 8)
              if base[y, x] and lum(pal[base[y, x] - 1]) > 185]
    mz_y1 = max(p[0] for p in lights)
    mz_x0 = min(p[1] for p in lights)
    mz_x1 = max(p[1] for p in lights)

    def clear_mouth(g):
        # Sin la última fila (la línea de la mandíbula) ni las esquinas del
        # hocico, que son parte del dibujo y no de la boca.
        for y in range(my, mz_y1):
            for x in range(max(mz_x0 + 1, ncx - 4), min(mz_x1, ncx + 5)):
                if g[y, x] and lum(pal[g[y, x] - 1]) < 170:
                    g[y, x] = muzzle

    def mouth_open(g):
        for x in range(ncx - 1, ncx + 2):
            put(g, my + 1, x, ex["black"])
            put(g, my + 4, x, ex["black"])
        for y in (my + 2, my + 3):
            put(g, y, ncx - 2, ex["black"])
            put(g, y, ncx + 2, ex["black"])
            for x in range(ncx - 1, ncx + 2):
                put(g, y, x, ex["mouth"] if y == my + 2 else blush)

    def mouth_flat(g):
        for x in range(ncx - 1, ncx + 2):
            put(g, my + 2, x, ex["black"])

    def mouth_frown(g):
        for x in range(ncx - 1, ncx + 2):
            put(g, my + 2, x, ex["black"])
        put(g, my + 3, ncx - 2, ex["black"])
        put(g, my + 3, ncx + 2, ex["black"])

    def mouth_o(g):
        for y in (my + 2, my + 3):
            for x in (ncx, ncx + 1):
                put(g, y, x, ex["mouth"])

    def brows_worried(g):
        # Cejas con el extremo interior más alto: gesto de preocupación.
        for box, inner_right in ((le, True), (re, False)):
            x0, y0, x1, _ = box
            xs = range(x0, x1 + 1)
            for k, x in enumerate(xs):
                rise = k if inner_right else (len(xs) - 1 - k)
                put(g, y0 - 2 - (1 if rise >= len(xs) - 1 else 0), x, ex["black"])

    def tears(g):
        put(g, le[3] + 1, le[0], ex["tear"])
        put(g, le[3] + 2, le[0], ex["tear"])
        put(g, re[3] + 1, re[2], ex["tear"])
        put(g, re[3] + 2, re[2], ex["tear"])

    def cheeks(g):
        for box, side in ((le, -1), (re, 1)):
            x = box[0] - 1 if side < 0 else box[2] + 1
            put(g, box[3] + 1, x, blush)
            put(g, box[3] + 1, x + side, blush)

    def mouth_chew(g):
        # Boca cerrada masticando: línea corta y los mofletes llenos. Alterna
        # con mouth_open y es ese abrir y cerrar lo que se lee como masticar.
        for x in range(ncx - 1, ncx + 2):
            put(g, my + 2, x, ex["black"])
        put(g, my + 1, ncx - 2, blush)
        put(g, my + 1, ncx + 2, blush)

    def zzz(g):
        # Z de 4x4: en 3x3 no cabe la diagonal y salía una "Ξ".
        x, y = re[2] + 3, re[1] - 8
        for dx in range(4):
            put(g, y, x + dx, ex["white"])
            put(g, y + 3, x + dx, ex["white"])
        put(g, y + 1, x + 2, ex["white"])
        put(g, y + 2, x + 1, ex["white"])

    frames = {}
    for e in EXPRS:
        g = base.copy()
        if e == "idle":
            pass
        elif e == "idle_blink":
            clear_eye(g, le, furL); clear_eye(g, re, furR)
            eye_line(g, le); eye_line(g, re)
        elif e == "happy":
            clear_eye(g, le, furL); clear_eye(g, re, furR)
            eye_arc(g, le); eye_arc(g, re); cheeks(g)
        elif e == "worried":
            brows_worried(g)
            clear_mouth(g); mouth_o(g)
        elif e == "sad":
            clear_eye(g, le, furL); clear_eye(g, re, furR)
            eye_line(g, le, drop=1); eye_line(g, re, drop=1)
            tears(g)
            clear_mouth(g); mouth_frown(g)
        elif e == "excited":
            put(g, le[3] - 1, le[0], ex["white"]); put(g, re[3] - 1, re[0], ex["white"])
            clear_mouth(g); mouth_open(g); cheeks(g)
        elif e == "level_up":
            clear_eye(g, le, furL); clear_eye(g, re, furR)
            eye_star(g, le); eye_star(g, re)
            clear_mouth(g); mouth_open(g)
        elif e == "sleepy":
            clear_eye(g, le, furL); clear_eye(g, re, furR)
            eye_line(g, le, drop=1); eye_line(g, re, drop=1)
            zzz(g)
        elif e == "disconnected":
            clear_eye(g, le, furL); clear_eye(g, re, furR)
            eye_x(g, le); eye_x(g, re)
            clear_mouth(g); mouth_flat(g)
        elif e in ("eat_open", "eat_chew"):
            # Ojos cerrados de gusto (^ ^) y mejillas: come y lo disfruta.
            clear_eye(g, le, furL); clear_eye(g, re, furR)
            eye_arc(g, le); eye_arc(g, re); cheeks(g)
            clear_mouth(g)
            if e == "eat_open":
                mouth_open(g)
            else:
                mouth_chew(g)
        frames[e] = g
    return frames


def make_ichu():
    """El manojo de ichu, indexado en ICHU_PAL (0 = transparente)."""
    g = np.zeros((ICHU_H, ICHU_W), np.uint8)
    for k, ((x0, y0), (x1, y1)) in enumerate(ICHU_BLADES):
        n = max(abs(x1 - x0), abs(y1 - y0))
        for i in range(n + 1):
            x = round(x0 + (x1 - x0) * i / n)
            y = round(y0 + (y1 - y0) * i / n)
            if x < 3:
                c = 1                       # el atado
            elif i >= n - 1:
                c = 4 if k % 2 else 3       # puntas: verdes o al sol
            else:
                c = 3 if k % 2 == 0 else 2  # hojas alternas, claras y oscuras
            g[y, x] = c
    g[4:7, 0:4] = 1                          # atado grueso: tres filas
    # Contorno: todo hueco que toque una hoja. No a la izquierda del atado:
    # ese extremo está dentro de la boca.
    solid = g > 0
    for y in range(ICHU_H):
        for x in range(1, ICHU_W):
            if solid[y, x]:
                continue
            if any(0 <= y + dy < ICHU_H and 0 <= x + dx < ICHU_W and solid[y + dy, x + dx]
                   for dy, dx in ((-1, 0), (1, 0), (0, -1), (0, 1))):
                g[y, x] = 5
    return g


def mouth_anchor(base, face):
    """Dónde entra el ichu: la comisura derecha de la boca.

    Sin cara (el huevo), un punto del costado derecho a media altura: el ichu
    se queda en el suelo junto al huevo y se lo va «tragando».
    """
    if face:
        nose = face["nose"]
        ncx = (nose[0] + nose[2]) // 2
        return ncx + 2, nose[3] + 1 + 2
    ys, xs = np.where(base > 0)
    y = int(ys.min() + (ys.max() - ys.min()) * 0.62)
    return int(np.where(base[y] > 0)[0].max()) - 1, y


# ── Salida ──────────────────────────────────────────────────────────────────
def rgb565(c):
    r, g, b = c
    return ((r & 0xF8) << 8) | ((g & 0xFC) << 3) | (b >> 3)


def emit_u8(out, name, arr):
    flat = [int(v) for v in np.asarray(arr).reshape(-1)]
    out.write(f"static const uint8_t {name}[] PROGMEM = {{\n")
    for i in range(0, len(flat), 24):
        out.write("    " + ", ".join(str(v) for v in flat[i:i + 24]) + ",\n")
    out.write("};\n\n")


def emit_pal(out, name, pal, size):
    vals = ["0x0000"] + [f"0x{rgb565(c):04X}" for c in pal]
    vals += ["0x0000"] * (size - len(vals))
    out.write(f"static const uint16_t {name}[{size}] = {{\n    ")
    out.write(", ".join(vals) + ",\n};\n\n")


def render(idx, pal):
    h, w = idx.shape
    im = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    p = im.load()
    for y in range(h):
        for x in range(w):
            if idx[y, x]:
                p[x, y] = pal[idx[y, x] - 1] + (255,)
    return im


def main():
    stages = []
    for name in STAGES:
        img, al = to_cells(os.path.join(SRC, name + ".png"), N)
        pal = pick_palette(img[al], maxn=PAL_SIZE - 1 - len(EXTRA), thr=34)
        base = quantize(img, al, pal)
        pal = pal + list(EXTRA.values())
        ex = {k: len(pal) - len(EXTRA) + i + 1 for i, k in enumerate(EXTRA)}
        face = find_face(base, pal)
        frames = make_faces(base, pal, face, ex) if face else None

        # Rectángulo de la cara: todo lo que cambia en alguna expresión.
        if frames:
            diff = np.zeros(base.shape, bool)
            for g in frames.values():
                diff |= g != base
            ys, xs = np.where(diff)
            rect = (int(xs.min()), int(ys.min()), int(xs.max() - xs.min() + 1),
                    int(ys.max() - ys.min() + 1))
        else:
            rect = (0, 0, 0, 0)

        # Corazones de la caricia: a los lados de la cabeza.
        ys, xs = np.where(base > 0)
        if face:
            hl = max(0, face["le"][0] - 10)
            hr = min(N - 7, face["re"][2] + 4)
            start, top = face["le"][1], 1
        else:
            hl, hr = max(0, xs.min() - 2), min(N - 7, xs.max() - 4)
            start, top = ys.min() + 12, max(0, ys.min() - 4)
        mx, my = mouth_anchor(base, face)
        assert mx + ICHU_W <= N and my - ICHU_ANCHOR_Y >= 0, f"el ichu se sale del lienzo en {name}"
        stages.append(dict(name=name, base=base, pal=pal, face=face, frames=frames,
                           rect=rect, hearts=(hl, hr, start, top), mouth=(mx, my)))
        print(f"{name:7s} {len(pal) - len(EXTRA):2d} colores propios  "
              f"cara={'si' if face else 'no'}  rect={rect}")

    bimg, bal = to_cells(os.path.join(SRC, "fondo.png"), BG_N, chroma=False)
    bpal = pick_palette(bimg.reshape(-1, 3), maxn=15, thr=22)
    bidx = quantize(bimg, bal, bpal)
    bpal_dim = [tuple(int(v * BG_DIM) for v in c) for c in bpal]

    # ── Cabecera ──
    with open(DST, "w", encoding="utf-8") as out:
        out.write("// ARCHIVO GENERADO por tools/import_art.py — no editar a mano.\n")
        out.write("// Fuente: assets/art/*.png. Sprites de la pantalla GC9A01; la OLED\n")
        out.write("// usa sprites.h.\n#pragma once\n\n#include <Arduino.h>\n\n")
        out.write(f"#define ART_W            {N}\n#define ART_H            {N}\n")
        out.write(f"#define ART_PAL_SIZE     {PAL_SIZE}\n")
        out.write(f"#define ART_FACE_SLOTS   {len(EXPRS)}   // 8 estados + parpadeo + comer\n")
        out.write(f"#define ART_FACE_BLINK   {EXPRS.index('idle_blink')}\n")
        out.write(f"#define ART_FACE_EAT_OPEN {EXPRS.index('eat_open')}\n")
        out.write(f"#define ART_FACE_EAT_CHEW {EXPRS.index('eat_chew')}\n")
        out.write(f"#define ART_ICHU_W       {ICHU_W}\n#define ART_ICHU_H       {ICHU_H}\n")
        out.write(f"#define ART_ICHU_ANCHOR_Y {ICHU_ANCHOR_Y}\n")
        out.write(f"#define ART_BG_W         {BG_N}\n#define ART_BG_SCALE     3\n\n")

        emit_u8(out, "ART_ICHU_PX", make_ichu())
        emit_pal(out, "ART_ICHU_PAL", ICHU_PAL, 8)

        for s in stages:
            n = s["name"].upper()
            emit_u8(out, f"ART_PX_{n}", s["base"])
            emit_pal(out, f"ART_PAL_{n}", s["pal"], PAL_SIZE)
            if s["frames"]:
                x, y, w, h = s["rect"]
                for i, e in enumerate(EXPRS):
                    emit_u8(out, f"ART_FACE_{n}_{i}", s["frames"][e][y:y + h, x:x + w])

        out.write("struct ArtStage {\n"
                  "  const uint8_t  *px;                    // ART_W x ART_H índices\n"
                  "  const uint16_t *pal;                   // RGB565, 0 = transparente\n"
                  "  uint8_t faceX, faceY, faceW, faceH;    // 0x0 = sin cara (huevo)\n"
                  "  const uint8_t  *face[ART_FACE_SLOTS];  // contenido del rectángulo\n"
                  "  uint8_t heartLX, heartRX;              // x de cada corazón\n"
                  "  uint8_t heartYStart, heartYTop;        // de dónde a dónde suben\n"
                  "  uint8_t mouthX, mouthY;                // comisura: por ahí entra el ichu\n"
                  "};\n\n")
        out.write("static const ArtStage ART_STAGES[] = {\n")
        for s in stages:
            n = s["name"].upper()
            x, y, w, h = s["rect"]
            if s["frames"]:
                faces = ", ".join(f"ART_FACE_{n}_{i}" for i in range(len(EXPRS)))
            else:
                faces = ", ".join(["nullptr"] * len(EXPRS))
            hl, hr, st, tp = s["hearts"]
            mx, my = s["mouth"]
            out.write(f"    {{ART_PX_{n}, ART_PAL_{n}, {x}, {y}, {w}, {h},\n"
                      f"     {{{faces}}},\n     {hl}, {hr}, {st}, {tp}, {mx}, {my}}},\n")
        out.write("};\n\n")
        emit_u8(out, "ART_BG_PX", bidx)
        emit_pal(out, "ART_BG_PAL", bpal_dim, 16)
    print(f"generado -> {DST}")

    # ── Vista previa en pantalla ──
    W = 240
    bg = render(bidx, bpal_dim).convert("RGB").resize((W, W), Image.NEAREST)
    sheet = Image.new("RGB", (W * 5 + 60, W + 20), (24, 24, 24))
    for i, s in enumerate(stages):
        scr = bg.copy()
        spr = render(s["base"], s["pal"]).resize((N * 2, N * 2), Image.NEAREST)
        scr.paste(spr, ((W - N * 2) // 2, (W - N * 2) // 2), spr)
        d = ImageDraw.Draw(scr)
        d.ellipse([2, 2, W - 3, W - 3], outline=(0xE8, 0xA3, 0x3D), width=2)
        d.text((W // 2 - 3 * len(LABELS[i]), 22), LABELS[i], fill=(0xF0, 0xE4, 0xCE))
        m = Image.new("L", (W, W), 0)
        ImageDraw.Draw(m).ellipse([0, 0, W - 1, W - 1], fill=255)
        o = Image.new("RGB", (W, W), (18, 18, 18))
        o.paste(scr, (0, 0), m)
        sheet.paste(o, (10 + i * (W + 10), 10))
    sheet.save(PREV_SCREEN)

    # ── Hoja de caras ──
    Z, PAD = 7, 6
    faced = [s for s in stages if s["frames"]]
    cw = 30 * Z
    ch = 26 * Z
    fs = Image.new("RGB", (len(EXPRS) * (cw + PAD) + 90, len(faced) * (ch + PAD) + 26), (42, 50, 44))
    d = ImageDraw.Draw(fs)
    for j, e in enumerate(EXPRS):
        d.text((90 + j * (cw + PAD) + 4, 6), e, fill=(235, 235, 235))
    for i, s in enumerate(faced):
        d.text((6, 26 + i * (ch + PAD) + ch // 2), LABELS[STAGES.index(s["name"])], fill=(235, 235, 235))
        le, re = s["face"]["le"], s["face"]["re"]
        cx = (le[0] + re[2]) // 2
        cy = (le[1] + s["face"]["nose"][3]) // 2
        x0, y0 = max(0, cx - 15), max(0, cy - 13)
        for j, e in enumerate(EXPRS):
            crop = render(s["frames"][e], s["pal"]).crop((x0, y0, x0 + 30, y0 + 26))
            tile = Image.new("RGB", (30, 26), (70, 64, 58))
            tile.paste(crop, (0, 0), crop)
            fs.paste(tile.resize((cw, ch), Image.NEAREST), (90 + j * (cw + PAD), 26 + i * (ch + PAD)))
    fs.save(PREV_FACES)
    print(f"vistas previas -> {PREV_SCREEN}\n                  {PREV_FACES}")


if __name__ == "__main__":
    main()
