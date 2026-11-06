#!/usr/bin/env python3
"""Genera los sprites A COLOR de la vizcacha -> firmware/include/sprites_color.h

Solo los usa la pantalla GC9A01. La OLED sigue con el pipeline monocromo
(gen_sprites.py + build_sprites.py), que NO se toca: es el plan B de la demo.

Idea: no se repinta el arte a mano. Las siluetas de sprite_art.py ya estan
validadas, asi que de ellas se DERIVAN las regiones de color:

    contorno   los pixeles del borde de la silueta
    luz        interior con aire arriba-izquierda  (foco a esa esquina)
    sombra     interior con masa abajo-derecha
    barriga    un ovalo en la parte baja del cuerpo
    base       todo lo demas

Cada nivel de evolucion trae su propia paleta, asi que la vizcacha cambia de
color al evolucionar ademas de cambiar de forma.

Formato de salida: 1 byte por pixel = indice de paleta. El indice 0 es
TRANSPARENTE, no un color. Con 48x48 son 2,3 KB por cuerpo; en flash sobra
sitio y evita el lio de empaquetar medios bytes.

Uso:  python gen_color_sprites.py
"""
import os
import sys

from PIL import Image, ImageDraw

import sprite_art
import gen_sprites

HERE = os.path.dirname(os.path.abspath(__file__))
DST = os.path.join(HERE, "..", "include", "sprites_color.h")
PREVIEW = os.path.join(HERE, "preview_sprites_color.png")

BODY_W = BODY_H = sprite_art.BODY_W
EXPR_W, EXPR_H = sprite_art.EXPR_W, sprite_art.EXPR_H

# ── Indices de paleta ───────────────────────────────────────────────────────
# El significado es el mismo en todos los niveles; lo que cambia es el color.
TRANSPARENT, OUTLINE, SHADOW, BASE, LIGHT, BELLY, FACE, EYE = range(8)
PALETTE_SIZE = 8

# ── Paletas por nivel ───────────────────────────────────────────────────────
# La vizcacha es un roedor andino: pelaje pardo grisaceo, barriga clara, orejas
# largas. La progresion va de un huevo calido a un adulto pardo y termina en un
# sabio plateado: se nota de un vistazo por que nivel va.
#
# Colores en RGB de 24 bits; el generador los pasa a RGB565.
PALETTES = {
    "body_0_huevo": {
        OUTLINE: (0x5A, 0x42, 0x30),
        SHADOW:  (0xC2, 0x9E, 0x6E),
        BASE:    (0xE0, 0xC2, 0x92),
        LIGHT:   (0xF8, 0xEC, 0xD2),
        BELLY:   (0xEC, 0xD6, 0xAC),
        FACE:    (0xF6, 0xE8, 0xC8),
        EYE:     (0x2A, 0x20, 0x18),
    },
    "body_1_cria": {
        OUTLINE: (0x4A, 0x38, 0x2C),
        SHADOW:  (0x8C, 0x72, 0x58),
        BASE:    (0xB4, 0x96, 0x74),
        LIGHT:   (0xD8, 0xC0, 0xA0),
        BELLY:   (0xE4, 0xD2, 0xB6),
        FACE:    (0xF6, 0xEA, 0xD8),
        EYE:     (0x24, 0x1C, 0x18),
    },
    "body_2_joven": {
        OUTLINE: (0x3E, 0x2E, 0x24),
        SHADOW:  (0x74, 0x5A, 0x42),
        BASE:    (0x9C, 0x7C, 0x5C),
        LIGHT:   (0xC6, 0xAA, 0x88),
        BELLY:   (0xDC, 0xC6, 0xA6),
        FACE:    (0xF2, 0xE4, 0xCE),
        EYE:     (0x20, 0x18, 0x14),
    },
    "body_3_adulto": {
        OUTLINE: (0x33, 0x28, 0x22),
        SHADOW:  (0x60, 0x50, 0x42),
        BASE:    (0x86, 0x72, 0x5E),
        LIGHT:   (0xB2, 0x9E, 0x88),
        BELLY:   (0xD4, 0xC2, 0xA8),
        FACE:    (0xEE, 0xE2, 0xCC),
        EYE:     (0x1C, 0x16, 0x12),
    },
    "body_4_sabio": {
        OUTLINE: (0x36, 0x33, 0x3E),
        SHADOW:  (0x76, 0x7A, 0x8C),
        BASE:    (0xA2, 0xA8, 0xB8),
        LIGHT:   (0xDC, 0xE2, 0xEE),
        BELLY:   (0xE0, 0xE4, 0xEC),
        FACE:    (0xF8, 0xF6, 0xF0),
        EYE:     (0x1A, 0x18, 0x1E),
    },
}

# Las expresiones se dibujan sobre el hueco de la cara, asi que van con su
# propia paleta minima: ojos y boca oscuros, con un brillo claro.
EXPR_PALETTE = {
    OUTLINE: (0x2A, 0x22, 0x1C),
    EYE:     (0x1A, 0x14, 0x10),
    LIGHT:   (0xFF, 0xFF, 0xFF),
}


def rgb565(rgb):
    r, g, b = rgb
    return ((r & 0xF8) << 8) | ((g & 0xFC) << 3) | (b >> 3)


# ── Derivacion de regiones ──────────────────────────────────────────────────
def silhouette(art):
    """Todos los pixeles encendidos del arte, sin recortar nada."""
    return {(x, y)
            for y, row in enumerate(art)
            for x, c in enumerate(row) if c == '#'}


def face_oval(face):
    """Zona de cara, donde despues se dibuja la expresion.

    En monocromo este ovalo se dejaba VACIO: cara negra y ojos encendidos, que
    en una OLED se lee perfectamente. En color un hueco es literalmente un
    agujero negro en mitad del bicho, asi que aqui se RELLENA.

    Se ajusta mas que en el pipeline monocromo (1 px de margen en vez de 3):
    con el margen ancho la cara se comia un tercio del cuerpo y, al ser de un
    tono parecido al de la barriga, las dos se fundian en una mancha clara.
    """
    fx, fy = face
    img = Image.new("L", (BODY_W, BODY_H), 0)
    ImageDraw.Draw(img).ellipse(
        [fx - 1, fy - 1, fx + EXPR_W, fy + EXPR_H], fill=255)
    return img.load()


def depth_map(solid):
    """Distancia de cada pixel al borde de la silueta, por erosiones sucesivas.

    depth 1 = borde, 2 = justo debajo, etc. Es lo que permite sombrear por
    profundidad en lugar de sondear a ojo: sin esto las zonas finas (orejas,
    patas, cola) salian moteadas y las anchas, planas.
    """
    depth = {}
    cur = set(solid)
    d = 1
    while cur:
        edge = {(x, y) for (x, y) in cur
                if any((x + dx, y + dy) not in cur
                       for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))}
        for p in edge:
            depth[p] = d
        cur -= edge
        d += 1
    return depth


def colorize_body(art, face, name):
    """Silueta -> matriz de indices de paleta."""
    solid = silhouette(art)
    hole = face_oval(face)
    depth = depth_map(solid)
    px = [[TRANSPARENT] * BODY_W for _ in range(BODY_H)]

    xs = [x for x, _ in solid]
    ys = [y for _, y in solid]
    x0, x1, y0, y1 = min(xs), max(xs), min(ys), max(ys)

    # Barriga: ovalo estrecho en la parte baja. Deliberadamente pequeño para
    # que el pelaje siga siendo lo que domina el sprite.
    bw, bh = (x1 - x0), (y1 - y0)
    belly = Image.new("L", (BODY_W, BODY_H), 0)
    ImageDraw.Draw(belly).ellipse(
        [x0 + bw * 0.34, y0 + bh * 0.58, x1 - bw * 0.34, y1 - bh * 0.10], fill=255)
    bpx = belly.load()

    for (x, y) in solid:
        d = depth[(x, y)]

        # El contorno se calcula sobre la silueta COMPLETA: asi el borde entre
        # cuerpo y cara no se dibuja como linea y la cara queda integrada.
        if d == 1:
            px[y][x] = OUTLINE
            continue

        if hole[x, y]:
            px[y][x] = FACE
            continue

        if bpx[x, y]:
            px[y][x] = BELLY
            continue

        # Luz rasante: la banda inmediatamente bajo el contorno se ilumina o se
        # oscurece segun por donde caiga el borde mas cercano. El foco esta
        # arriba a la izquierda. En el interior profundo va el color base.
        if d <= 3:
            up_left = depth.get((x - 2, y - 2), 0)
            down_right = depth.get((x + 2, y + 2), 0)
            if up_left < down_right:
                px[y][x] = LIGHT
            elif down_right < up_left:
                px[y][x] = SHADOW
            else:
                px[y][x] = BASE
        else:
            px[y][x] = BASE

    return px


def colorize_expr(img):
    """Expresion monocroma (negro = encendido) -> indices de paleta."""
    src = img.convert("L").load()
    px = [[TRANSPARENT] * EXPR_W for _ in range(EXPR_H)]
    for y in range(EXPR_H):
        for x in range(EXPR_W):
            if src[x, y] < 128:
                px[y][x] = EYE
    return px


# ── Salida ──────────────────────────────────────────────────────────────────
def emit_indexed(out, name, px, w, h):
    out.write(f"// {w}x{h}, 1 byte por pixel (indice de paleta, 0 = transparente)\n")
    out.write(f"static const uint8_t {name}[] PROGMEM = {{\n")
    for row in px:
        out.write("    " + ", ".join(str(v) for v in row) + ",\n")
    out.write("};\n\n")


def emit_palette(out, name, pal):
    out.write(f"static const uint16_t {name}[SPRITE_PALETTE_SIZE] = {{\n    ")
    vals = []
    for i in range(PALETTE_SIZE):
        vals.append("0x0000" if i == TRANSPARENT else f"0x{rgb565(pal[i]):04X}")
    out.write(", ".join(vals))
    out.write(",\n};\n\n")


def preview(bodies, exprs, scale=4):
    """Hoja de contactos ampliada, para juzgar el arte sin subir firmware."""
    cols = max(len(bodies), len(exprs))
    cell_w, cell_h = BODY_W * scale, BODY_H * scale
    img = Image.new("RGB", (cols * cell_w, cell_h * 2), (0x10, 0x12, 0x1A))

    for i, (name, px, pal) in enumerate(bodies):
        cell = Image.new("RGB", (BODY_W, BODY_H), (0x10, 0x12, 0x1A))
        cp = cell.load()
        for y in range(BODY_H):
            for x in range(BODY_W):
                if px[y][x] != TRANSPARENT:
                    cp[x, y] = pal[px[y][x]]
        img.paste(cell.resize((cell_w, cell_h), Image.NEAREST), (i * cell_w, 0))

    for i, (name, px) in enumerate(exprs):
        # Fondo del tono de cara del adulto: es sobre eso donde se van a ver.
        cell = Image.new("RGB", (EXPR_W, EXPR_H), PALETTES["body_3_adulto"][FACE])
        cp = cell.load()
        for y in range(EXPR_H):
            for x in range(EXPR_W):
                if px[y][x] != TRANSPARENT:
                    cp[x, y] = EXPR_PALETTE[EYE]
        s = min(cell_w // EXPR_W, cell_h // EXPR_H)
        img.paste(cell.resize((EXPR_W * s, EXPR_H * s), Image.NEAREST),
                  (i * cell_w, cell_h + (cell_h - EXPR_H * s) // 2))

    img.save(PREVIEW)
    print(f"vista previa -> {PREVIEW}")


def main():
    bodies, exprs = [], []

    for name, (art, face) in sprite_art.BODIES.items():
        px = colorize_body(art, face, name)
        bodies.append((name, px, PALETTES[name]))

    for name, fn in gen_sprites.EXPRESSIONS:
        exprs.append((name, colorize_expr(fn())))

    with open(DST, "w") as out:
        out.write("// ARCHIVO GENERADO por tools/gen_color_sprites.py\n")
        out.write("// No editar a mano: el arte vive en tools/sprite_art.py y las\n")
        out.write("// paletas en tools/gen_color_sprites.py.\n")
        out.write("//\n")
        out.write("// Sprites indexados para la pantalla GC9A01. La OLED usa sprites.h.\n")
        out.write("#pragma once\n\n#include <Arduino.h>\n\n")
        out.write(f"#define SPRITE_PALETTE_SIZE {PALETTE_SIZE}\n")
        out.write("#define SPRITE_TRANSPARENT 0\n\n")
        out.write(f"#define SPRITEC_BODY_W {BODY_W}\n")
        out.write(f"#define SPRITEC_BODY_H {BODY_H}\n")
        out.write(f"#define SPRITEC_EXPR_W {EXPR_W}\n")
        out.write(f"#define SPRITEC_EXPR_H {EXPR_H}\n\n")

        for name, px, pal in bodies:
            emit_indexed(out, "C_" + name.upper(), px, BODY_W, BODY_H)
            emit_palette(out, "PAL_" + name.upper(), pal)

        for name, px in exprs:
            emit_indexed(out, "C_" + name.upper(), px, EXPR_W, EXPR_H)

        out.write("static const uint16_t PAL_EXPR[SPRITE_PALETTE_SIZE] = {\n    ")
        expr_pal = {i: EXPR_PALETTE.get(i, (0, 0, 0)) for i in range(PALETTE_SIZE)}
        out.write(", ".join("0x0000" if i == TRANSPARENT else f"0x{rgb565(expr_pal[i]):04X}"
                            for i in range(PALETTE_SIZE)))
        out.write(",\n};\n\n")

        out.write("struct BodySpriteC {\n"
                  "  const uint8_t  *px;    // indices de paleta\n"
                  "  const uint16_t *pal;   // RGB565, PALETTE_SIZE entradas\n"
                  "  uint8_t faceX;\n"
                  "  uint8_t faceY;\n"
                  "};\n\n")
        out.write("static const BodySpriteC SPRITEC_BODIES[] = {\n")
        for name, _, _ in bodies:
            fx, fy = sprite_art.BODIES[name][1]
            out.write(f"    {{C_{name.upper()}, PAL_{name.upper()}, {fx}, {fy}}},\n")
        out.write("};\n\n")

        out.write("struct ExprSpriteC {\n"
                  "  const uint8_t *f0;\n"
                  "  const uint8_t *f1;   // nullptr si el estado es estatico\n"
                  "};\n\n")
        names = {n for n, _ in exprs}
        out.write("static const ExprSpriteC SPRITEC_EXPRESSIONS[] = {\n")
        for state in ("idle", "happy", "worried", "sad", "excited",
                      "level_up", "sleepy", "disconnected"):
            f0 = f"C_EXPR_{state.upper()}"
            f1n = f"expr_{state}_1"
            f1 = f"C_EXPR_{state.upper()}_1" if f1n in names else "nullptr"
            out.write(f"    {{{f0}, {f1}}},   // {state}\n")
        out.write("};\n")

    print(f"generado -> {DST}")
    preview(bodies, exprs)


if __name__ == "__main__":
    main()
