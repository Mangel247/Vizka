#!/usr/bin/env python3
"""Convierte un PNG en blanco y negro a un array C compatible con Adafruit GFX.

Uso:
    python png_to_bitmap.py huevo_idle.png SPRITE_HUEVO_IDLE

Genera por stdout algo listo para pegar en firmware/include/sprites.h:
    #define SPRITE_HUEVO_IDLE_W 32
    #define SPRITE_HUEVO_IDLE_H 32
    static const unsigned char SPRITE_HUEVO_IDLE[] PROGMEM = { ... };

Reglas de la imagen fuente:
  - Cualquier pixel NO blanco (u opaco oscuro) se considera "encendido" (bit 1).
  - Formato de salida: 1 bpp, MSB primero, ceil(ancho/8) bytes por fila.

Requiere Pillow:  pip install pillow
"""
import sys
from PIL import Image


def convert(path: str, name: str) -> str:
    img = Image.open(path).convert("RGBA")
    w, h = img.size
    px = img.load()

    lines = [
        f"#define {name}_W {w}",
        f"#define {name}_H {h}",
        f"static const unsigned char {name}[] PROGMEM = {{",
    ]

    row_bytes = (w + 7) // 8
    for y in range(h):
        vals = []
        for b in range(row_bytes):
            byte = 0
            for bit in range(8):
                x = b * 8 + bit
                if x < w:
                    r, g, bl, a = px[x, y]
                    on = a > 128 and (r + g + bl) / 3 < 128  # opaco y oscuro
                    if on:
                        byte |= 1 << (7 - bit)
            vals.append(f"0x{byte:02X}")
        lines.append("    " + ", ".join(vals) + ",")

    lines.append("};")
    return "\n".join(lines)


if __name__ == "__main__":
    if len(sys.argv) != 3:
        print(__doc__)
        sys.exit(1)
    print(convert(sys.argv[1], sys.argv[2]))
