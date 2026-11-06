#!/usr/bin/env python3
"""Hoja de contactos ampliada de los sprites, para revisarlos a simple vista.

Fila 1: los 5 cuerpos.
Fila 2: cada cuerpo con la expresion neutra encima (composicion real).
Fila 3: el adulto con cada una de las 8 expresiones.

Uso:  python preview_sprites.py
"""
import os
from PIL import Image

Z = 5
S = os.path.join(os.path.dirname(__file__), "..", "assets", "sprites")

BODIES = ["body_0_huevo", "body_1_cria", "body_2_joven", "body_3_adulto", "body_4_sabio"]
EXPRS = ["expr_idle", "expr_happy", "expr_worried", "expr_sad",
         "expr_excited", "expr_level_up", "expr_sleepy", "expr_disconnected"]


def load(name):
    return Image.open(os.path.join(S, name + ".png")).convert("L")


def compose(body_name, expr_name, anchors):
    base = load(body_name).copy()
    expr = load(expr_name)
    ax, ay = anchors[body_name]
    base.paste(0, (ax, ay), expr.point(lambda p: 255 if p < 128 else 0))
    return base


def main():
    anchors = {}
    for line in open(os.path.join(S, "anchors.txt")):
        k, x, y = line.split()
        anchors[k] = (int(x), int(y))

    cell = 48 * Z + 8
    cols = max(len(BODIES), len(EXPRS))
    sheet = Image.new("L", (cell * cols, cell * 3), 255)

    for i, b in enumerate(BODIES):
        sheet.paste(load(b).resize((48 * Z, 48 * Z), Image.NEAREST), (i * cell + 4, 4))
        sheet.paste(compose(b, "expr_idle", anchors).resize((48 * Z, 48 * Z), Image.NEAREST),
                    (i * cell + 4, cell + 4))

    for i, e in enumerate(EXPRS):
        sheet.paste(compose("body_3_adulto", e, anchors).resize((48 * Z, 48 * Z), Image.NEAREST),
                    (i * cell + 4, cell * 2 + 4))

    out = os.path.join(os.path.dirname(__file__), "preview_sprites.png")
    sheet.save(out)
    print(out, sheet.size)


if __name__ == "__main__":
    main()
