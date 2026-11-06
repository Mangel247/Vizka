#!/usr/bin/env python3
"""Convierte los PNG de assets/sprites/ en firmware/include/sprites.h.

Este es el puente entre el arte y el firmware: dibujas los PNG, ejecutas esto,
y el firmware ya usa los nuevos sin tocar una linea de codigo.

Formato de salida: Adafruit GFX (1 bit por pixel, MSB primero,
ceil(ancho/8) bytes por fila). NEGRO en el PNG = pixel encendido.

Uso:  python build_sprites.py
"""
import os
import sys
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "..", "assets", "sprites")
DST = os.path.join(HERE, "..", "include", "sprites.h")

# El orden DEBE coincidir con los estados de docs/protocolo-ble.md.
STATES = ["idle", "happy", "worried", "sad", "excited", "level_up", "sleepy", "disconnected"]
BODIES = ["body_0_huevo", "body_1_cria", "body_2_joven", "body_3_adulto", "body_4_sabio"]


def to_bitmap(path):
    """PNG -> (bytes, ancho, alto) en formato Adafruit GFX."""
    img = Image.open(path).convert("L")
    w, h = img.size
    px = img.load()
    row_bytes = (w + 7) // 8
    data = []
    for y in range(h):
        for b in range(row_bytes):
            byte = 0
            for bit in range(8):
                x = b * 8 + bit
                if x < w and px[x, y] < 128:      # oscuro = encendido
                    byte |= 1 << (7 - bit)
            data.append(byte)
    return data, w, h


def emit_array(out, name, data, w, h):
    out.write(f"// {w}x{h}\n")
    out.write(f"static const unsigned char {name}[] PROGMEM = {{\n")
    row_bytes = (w + 7) // 8
    for i in range(0, len(data), row_bytes):
        row = ", ".join(f"0x{b:02X}" for b in data[i:i + row_bytes])
        out.write(f"    {row},\n")
    out.write("};\n\n")


def main():
    if not os.path.isdir(SRC):
        sys.exit(f"No existe {SRC}. Ejecuta antes gen_sprites.py o pon ahi tus PNG.")

    anchors = {}
    anchor_file = os.path.join(SRC, "anchors.txt")
    if os.path.exists(anchor_file):
        for line in open(anchor_file):
            k, x, y = line.split()
            anchors[k] = (int(x), int(y))

    with open(DST, "w", encoding="utf-8") as out:
        out.write("// ── Vizka · Sprites ───────────────────────────────────────────\n")
        out.write("// ARCHIVO GENERADO. No editar a mano: se sobrescribe.\n")
        out.write("// Se produce con firmware/tools/build_sprites.py a partir de\n")
        out.write("// los PNG de firmware/assets/sprites/.\n")
        out.write("#pragma once\n\n#include <Arduino.h>\n\n")

        body_w = body_h = expr_w = expr_h = 0

        out.write("// ── Cuerpos (uno por nivel de evolucion) ──────────────────────\n")
        for name in BODIES:
            path = os.path.join(SRC, name + ".png")
            data, w, h = to_bitmap(path)
            body_w, body_h = w, h
            emit_array(out, name.upper(), data, w, h)

        out.write("// ── Expresiones (una por estado) ──────────────────────────────\n")
        present = {}
        for st in STATES:
            for suffix in ("", "_1"):
                name = f"expr_{st}{suffix}"
                path = os.path.join(SRC, name + ".png")
                if os.path.exists(path):
                    data, w, h = to_bitmap(path)
                    expr_w, expr_h = w, h
                    emit_array(out, name.upper(), data, w, h)
                    present[name] = True

        out.write(f"#define SPRITE_BODY_W {body_w}\n")
        out.write(f"#define SPRITE_BODY_H {body_h}\n")
        out.write(f"#define SPRITE_EXPR_W {expr_w}\n")
        out.write(f"#define SPRITE_EXPR_H {expr_h}\n\n")

        out.write("// Cada cuerpo declara donde va la cara: el hueco cambia de\n")
        out.write("// sitio segun el nivel, y la expresion se dibuja encima ahi.\n")
        out.write("struct BodySprite {\n")
        out.write("  const unsigned char *bmp;\n")
        out.write("  uint8_t faceX;\n")
        out.write("  uint8_t faceY;\n")
        out.write("};\n\n")
        out.write("static const BodySprite SPRITE_BODIES[] = {\n")
        for name in BODIES:
            ax, ay = anchors.get(name, (14, 18))
            out.write(f"    {{{name.upper()}, {ax}, {ay}}},\n")
        out.write("};\n")
        out.write(f"static const uint8_t SPRITE_BODY_COUNT = {len(BODIES)};\n\n")

        out.write("// f1 es el segundo frame de animacion; nullptr si el estado\n")
        out.write("// es estatico. El motor alterna entre f0 y f1 si existe.\n")
        out.write("struct ExprSprite {\n")
        out.write("  const unsigned char *f0;\n")
        out.write("  const unsigned char *f1;\n")
        out.write("};\n\n")
        out.write("// Indexado por el orden de estados del protocolo.\n")
        out.write("static const ExprSprite SPRITE_EXPRESSIONS[] = {\n")
        for st in STATES:
            f0 = f"EXPR_{st.upper()}"
            f1 = f"EXPR_{st.upper()}_1" if f"expr_{st}_1" in present else "nullptr"
            out.write(f"    {{{f0}, {f1}}},   // {st}\n")
        out.write("};\n")
        out.write(f"static const uint8_t SPRITE_EXPR_COUNT = {len(STATES)};\n")

    size = os.path.getsize(DST)
    print(f"Generado {os.path.normpath(DST)} ({size} bytes)")
    print(f"  {len(BODIES)} cuerpos {body_w}x{body_h}")
    print(f"  {len(present)} expresiones {expr_w}x{expr_h}")


if __name__ == "__main__":
    main()
