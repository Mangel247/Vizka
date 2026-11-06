#!/usr/bin/env python3
"""Genera los sprites de la vizcacha como PNG monocromos.

Convención: NEGRO = pixel encendido en la OLED, blanco = apagado.
Salida: firmware/assets/sprites/*.png

Uso:  python gen_sprites.py
"""
import os
from PIL import Image, ImageDraw

BODY = 48          # lienzo de los cuerpos
EXPR_W, EXPR_H = 20, 12
ON, OFF = 0, 255   # negro encendido

OUT = os.path.join(os.path.dirname(__file__), "..", "assets", "sprites")


def canvas(w, h):
    img = Image.new("L", (w, h), OFF)
    return img, ImageDraw.Draw(img)


import sprite_art


def from_ascii(art, face=None):
    """Convierte el arte ASCII en imagen: '#' = pixel encendido (negro).

    Si se indica [face] = (x, y), se recorta ahi un ovalo apagado: el cuerpo va
    relleno (estilo Tamagotchi, que lee mucho mejor en monocromo) y la cara
    necesita un hueco donde la expresion sea visible.
    """
    h, w = len(art), len(art[0])
    img, d = canvas(w, h)
    px = img.load()
    for y, row in enumerate(art):
        for x, c in enumerate(row):
            if c == '#':
                px[x, y] = ON
    if face is not None:
        fx, fy = face
        # Un poco mas grande que la expresion (20x12) para que respire.
        d.ellipse([fx - 3, fy - 3, fx + EXPR_W + 2, fy + EXPR_H + 2], fill=OFF)
    return img


def crack(img):
    """Grieta del huevo: linea APAGADA sobre el cascaron relleno."""
    d = ImageDraw.Draw(img)
    d.line([6, 15, 13, 10, 19, 17, 26, 9, 33, 16, 41, 12], fill=OFF, width=2)
    d.line([12, 38, 18, 33, 24, 39, 30, 34, 36, 40], fill=OFF, width=2)
    return img


# ── Expresiones ─────────────────────────────────────────────────────────────
# Lienzo 20x12: solo ojos y boca. Se superponen sobre el hueco de la cara.
# Centro en x=10; ojos en x=5 y x=15.

L, R, CX = 5, 15, 10


def expr_idle():
    img, d = canvas(EXPR_W, EXPR_H)
    for cx in (L, R):
        d.ellipse([cx - 2, 2, cx + 2, 6], fill=ON)
    d.line([CX - 2, 9, CX + 2, 9], fill=ON)
    return img


def expr_idle_1():
    """Parpadeo: mismo gesto con los ojos cerrados."""
    img, d = canvas(EXPR_W, EXPR_H)
    for cx in (L, R):
        d.line([cx - 2, 4, cx + 2, 4], fill=ON, width=2)
    d.line([CX - 2, 9, CX + 2, 9], fill=ON)
    return img


def expr_happy():
    img, d = canvas(EXPR_W, EXPR_H)
    for cx in (L, R):
        d.arc([cx - 3, 1, cx + 3, 7], 190, 350, fill=ON, width=2)
    d.arc([CX - 4, 5, CX + 4, 11], 20, 160, fill=ON, width=2)
    return img


def expr_happy_1():
    img, d = canvas(EXPR_W, EXPR_H)
    for cx in (L, R):
        d.arc([cx - 3, 0, cx + 3, 6], 190, 350, fill=ON, width=2)
    d.arc([CX - 5, 4, CX + 5, 11], 20, 160, fill=ON, width=2)   # sonrisa mas amplia
    return img


def expr_worried():
    img, d = canvas(EXPR_W, EXPR_H)
    for cx in (L, R):
        d.ellipse([cx - 2, 4, cx + 2, 8], fill=ON)
    d.line([1, 1, 7, 3], fill=ON)                    # cejas inclinadas hacia dentro
    d.line([18, 1, 12, 3], fill=ON)
    d.arc([CX - 4, 8, CX, 12], 200, 340, fill=ON)    # boca ondulada
    d.arc([CX, 9, CX + 4, 13], 20, 160, fill=ON)
    return img


def expr_sad():
    img, d = canvas(EXPR_W, EXPR_H)
    for cx in (L, R):
        d.arc([cx - 3, 2, cx + 3, 8], 20, 160, fill=ON, width=2)   # ojos caidos
    d.line([1, 1, 6, 3], fill=ON)
    d.line([18, 1, 13, 3], fill=ON)
    d.arc([CX - 3, 9, CX + 3, 14], 200, 340, fill=ON, width=2)     # boca hacia abajo
    d.line([R + 3, 6, R + 3, 9], fill=ON, width=2)                 # lagrima
    return img


def expr_excited():
    img, d = canvas(EXPR_W, EXPR_H)
    for cx in (L, R):                                # ojos como destellos
        d.line([cx - 3, 4, cx + 3, 4], fill=ON)
        d.line([cx, 1, cx, 7], fill=ON)
        d.line([cx - 2, 2, cx + 2, 6], fill=ON)
        d.line([cx - 2, 6, cx + 2, 2], fill=ON)
    d.ellipse([CX - 3, 8, CX + 3, 12], outline=ON, width=2)   # boca abierta
    return img


def expr_level_up():
    img, d = canvas(EXPR_W, EXPR_H)
    for cx in (L, R):
        d.arc([cx - 3, 2, cx + 3, 8], 190, 350, fill=ON, width=2)
    d.ellipse([CX - 3, 7, CX + 3, 12], outline=ON, width=2)
    d.line([0, 0, 2, 2], fill=ON)                    # destellos a los lados
    d.line([19, 0, 17, 2], fill=ON)
    return img


def expr_sleepy():
    img, d = canvas(EXPR_W, EXPR_H)
    for cx in (L, R):
        d.line([cx - 3, 5, cx + 3, 5], fill=ON, width=2)     # ojos cerrados
    d.ellipse([CX - 2, 8, CX + 2, 12], outline=ON)           # bostezo
    d.line([16, 0, 19, 0, 16, 3, 19, 3], fill=ON)            # "z"
    return img


def expr_disconnected():
    img, d = canvas(EXPR_W, EXPR_H)
    for cx in (L, R):                                # ojos en aspa
        d.line([cx - 3, 2, cx + 3, 7], fill=ON, width=2)
        d.line([cx + 3, 2, cx - 3, 7], fill=ON, width=2)
    d.line([CX - 4, 11, CX - 1, 10, CX + 1, 12, CX + 4, 11], fill=ON)
    return img


BODIES = [
    (name, (lambda a=art, anc=anchor, n=name:
            (crack(from_ascii(a, anc)) if "huevo" in n else from_ascii(a, anc), anc)))
    for name, (art, anchor) in sprite_art.BODIES.items()
]

EXPRESSIONS = [
    ("expr_idle", expr_idle),
    ("expr_idle_1", expr_idle_1),
    ("expr_happy", expr_happy),
    ("expr_happy_1", expr_happy_1),
    ("expr_worried", expr_worried),
    ("expr_sad", expr_sad),
    ("expr_excited", expr_excited),
    ("expr_level_up", expr_level_up),
    ("expr_sleepy", expr_sleepy),
    ("expr_disconnected", expr_disconnected),
]


def main():
    os.makedirs(OUT, exist_ok=True)
    anchors = {}

    for name, fn in BODIES:
        img, anchor = fn()
        img.point(lambda p: 0 if p < 128 else 255).save(os.path.join(OUT, name + ".png"))
        anchors[name] = anchor
        print(f"{name}.png  cara en {anchor}")

    for name, fn in EXPRESSIONS:
        img = fn()
        img.point(lambda p: 0 if p < 128 else 255).save(os.path.join(OUT, name + ".png"))
        print(f"{name}.png")

    with open(os.path.join(OUT, "anchors.txt"), "w") as f:
        for k, v in anchors.items():
            f.write(f"{k} {v[0]} {v[1]}\n")


if __name__ == "__main__":
    main()
