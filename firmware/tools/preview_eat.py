#!/usr/bin/env python3
"""Vista previa de la animación de comer, tal como la pinta la GC9A01.

Reproduce en Python lo que hacen animation.cpp (tiempos, mordiscos, manojo que
se mete en la boca, corazones al saborear) y display_gc9a01.cpp (capas: fondo,
mascota a x2, manojo delante, corazones delante). Sirve para ajustar el arte o
los tiempos sin subir el firmware.

Salida:
  tools/preview_art_comer.png   fotogramas clave de cada etapa
  tools/preview_art_comer.gif   la animación de la cría, en bucle

Uso:  python preview_eat.py      (después de import_art.py)
"""
import os

import numpy as np
from PIL import Image, ImageDraw

import import_art as A

HERE = os.path.dirname(os.path.abspath(__file__))
OUT_PNG = os.path.join(HERE, "preview_art_comer.png")
OUT_GIF = os.path.join(HERE, "preview_art_comer.gif")

# ── Mismos números que include/animation.h ──────────────────────────────────
EAT_CHEW_MS, EAT_TUFT_MS, EAT_SAVOR_MS, EAT_STEPS = 160, 960, 1400, 4
PET_SWAY_MS, PET_BOB_MS = 900, 450
HEART_CYCLE, HEART_VISIBLE, HEART_STEPS = 1000, 800, 24
HEART = [".##.##.", "#######", "#######", ".#####.", "..###..", "...#..."]
HEART_COL = (0xE8, 0x58, 0x70)
SIN16 = [0, 49, 90, 118, 127, 118, 90, 49, 0, -49, -90, -118, -127, -118, -90, -49]


def wave(now, period, amp, hop):
    v = SIN16[(now % period) * 16 // period] * amp // 127
    return -abs(v) if hop else v


def frame(now, elapsed, chew_ms):
    """Lo mismo que eatFrame(): (dx, dy, boca_abierta, tramo_ichu, corazones)."""
    if elapsed < chew_ms:
        open_ = (elapsed // EAT_CHEW_MS) % 2 == 0
        step = (elapsed % EAT_TUFT_MS) * EAT_STEPS // EAT_TUFT_MS
        return 0, (-1 if open_ else 0), open_, step, []
    savor = elapsed - chew_ms
    hearts = []
    for i in range(2):
        t = (savor + i * HEART_CYCLE // 2) % HEART_CYCLE
        if t < HEART_VISIBLE:
            step = t * HEART_STEPS // HEART_VISIBLE
            hearts.append((i, step * 255 // (HEART_STEPS - 1)))
    return wave(now, PET_SWAY_MS, 2, False), wave(now, PET_BOB_MS, 1, True), False, None, hearts


def load_stages():
    stages = []
    for name in A.STAGES:
        img, al = A.to_cells(os.path.join(A.SRC, name + ".png"), A.N)
        pal = A.pick_palette(img[al], maxn=A.PAL_SIZE - 1 - len(A.EXTRA), thr=34)
        base = A.quantize(img, al, pal)
        pal = pal + list(A.EXTRA.values())
        ex = {k: len(pal) - len(A.EXTRA) + i + 1 for i, k in enumerate(A.EXTRA)}
        face = A.find_face(base, pal)
        frames = A.make_faces(base, pal, face, ex) if face else None
        ys, xs = np.where(base > 0)
        if face:
            hl, hr = max(0, face["le"][0] - 10), min(A.N - 7, face["re"][2] + 4)
            hs, ht = face["le"][1], 1
        else:
            hl, hr = max(0, xs.min() - 2), min(A.N - 7, xs.max() - 4)
            hs, ht = ys.min() + 12, max(0, ys.min() - 4)
        stages.append(dict(name=name, base=base, pal=pal, frames=frames,
                           mouth=A.mouth_anchor(base, face), hearts=(hl, hr, hs, ht)))
    return stages


def sprite(st, open_, step, hearts):
    """El sprite de 72x72 ya compuesto, como petPixel()."""
    g = st["base"] if st["frames"] is None else st["frames"]["eat_open" if open_ else "eat_chew"]
    im = A.render(g, st["pal"])
    px = im.load()
    if step is not None:
        ichu = A.make_ichu()
        mx, my = st["mouth"]
        x0 = mx - step * A.ICHU_W // EAT_STEPS
        for y in range(A.ICHU_H):
            for x in range(A.ICHU_W):
                c = ichu[y, x]
                sx, sy = x0 + x, my - A.ICHU_ANCHOR_Y + y
                if c and sx >= mx:
                    px[sx, sy] = A.ICHU_PAL[c - 1] + (255,)
    hl, hr, hs, ht = st["hearts"]
    for i, rise in hearts:
        hx0 = hl if i == 0 else hr
        hy0 = hs - (hs - ht) * rise // 255
        for y, row in enumerate(HEART):
            for x, ch in enumerate(row):
                if ch == "#" and 0 <= hx0 + x < A.N and 0 <= hy0 + y < A.N:
                    px[hx0 + x, hy0 + y] = HEART_COL + (255,)
    return im


def screen(bg, st, now, elapsed, chew_ms, W=240):
    dx, dy, open_, step, hearts = frame(now, elapsed, chew_ms)
    scr = bg.copy()
    spr = sprite(st, open_, step, hearts).resize((A.N * 2, A.N * 2), Image.NEAREST)
    scr.paste(spr, ((W - A.N * 2) // 2 + dx * 2, (W - A.N * 2) // 2 + dy * 2), spr)
    m = Image.new("L", (W, W), 0)
    ImageDraw.Draw(m).ellipse([0, 0, W - 1, W - 1], fill=255)
    o = Image.new("RGB", (W, W), (18, 18, 18))
    o.paste(scr, (0, 0), m)
    return o


def main():
    stages = load_stages()
    bimg, bal = A.to_cells(os.path.join(A.SRC, "fondo.png"), A.BG_N, chroma=False)
    bpal = A.pick_palette(bimg.reshape(-1, 3), maxn=15, thr=22)
    bidx = A.quantize(bimg, bal, bpal)
    bpal_dim = [tuple(int(v * A.BG_DIM) for v in c) for c in bpal]
    bg = A.render(bidx, bpal_dim).convert("RGB").resize((240, 240), Image.NEAREST)

    # Un bocado suelto: un manojo masticado y luego saboreado.
    chew = EAT_TUFT_MS
    keys = [0, 170, 330, 500, 650, 800, chew + 150, chew + 500]
    W, PAD = 160, 6
    sheet = Image.new("RGB", (len(keys) * (W + PAD) + 70, len(stages) * (W + PAD) + 24), (30, 30, 30))
    d = ImageDraw.Draw(sheet)
    for j, t in enumerate(keys):
        d.text((70 + j * (W + PAD) + 4, 6), f"{t} ms" + (" (saborea)" if t >= chew else ""),
               fill=(230, 230, 230))
    for i, st in enumerate(stages):
        d.text((6, 24 + i * (W + PAD) + W // 2), A.LABELS[i], fill=(230, 230, 230))
        for j, t in enumerate(keys):
            sheet.paste(screen(bg, st, t, t, chew).resize((W, W), Image.NEAREST),
                        (70 + j * (W + PAD), 24 + i * (W + PAD)))
    sheet.save(OUT_PNG)

    # Animación: tres bocados seguidos (dos manojos) y el saboreo, a 25 fps.
    cria = stages[1]
    chew = 2 * EAT_TUFT_MS
    gif = [screen(bg, cria, t, t, chew) for t in range(0, chew + EAT_SAVOR_MS, 40)]
    gif[0].save(OUT_GIF, save_all=True, append_images=gif[1:], duration=40, loop=0)
    print(f"vistas previas -> {OUT_PNG}\n                  {OUT_GIF}")


if __name__ == "__main__":
    main()
