#!/usr/bin/env python3
"""Exporta los sprites a la app Android, con transparencia.

Misma fuente de arte que el firmware, dos salidas distintas:
  - firmware  -> mapa de bits de 1 bit (build_sprites.py)
  - app       -> PNG RGBA con fondo transparente

Asi el personaje es LITERALMENTE el mismo en el dispositivo y en el movil, que
es lo que da identidad al producto.

Uso:  python export_app_assets.py
"""
import os
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "..", "assets", "sprites")
DST = os.path.join(HERE, "..", "..", "app", "app", "src", "main", "res", "drawable-nodpi")
KT = os.path.join(HERE, "..", "..", "app", "app", "src", "main", "java",
                  "pe", "vizka", "app", "ui", "PetSprites.kt")

BODIES = ["body_0_huevo", "body_1_cria", "body_2_joven", "body_3_adulto", "body_4_sabio"]
STATES = ["idle", "happy", "worried", "sad", "excited", "level_up", "sleepy", "disconnected"]


def to_rgba(path):
    """Negro -> opaco blanco; blanco -> transparente.

    Se exporta en blanco para poder teñirlo desde Compose con un ColorFilter:
    asi el mismo asset sirve para tema claro y oscuro.
    """
    img = Image.open(path).convert("L")
    w, h = img.size
    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    src, dst = img.load(), out.load()
    for y in range(h):
        for x in range(w):
            if src[x, y] < 128:
                dst[x, y] = (255, 255, 255, 255)
    return out


def main():
    os.makedirs(DST, exist_ok=True)

    anchors = {}
    for line in open(os.path.join(SRC, "anchors.txt")):
        k, x, y = line.split()
        anchors[k] = (int(x), int(y))

    exported = []
    for name in BODIES:
        to_rgba(os.path.join(SRC, name + ".png")).save(os.path.join(DST, name + ".png"))
        exported.append(name)

    for st in STATES:
        name = f"expr_{st}"
        to_rgba(os.path.join(SRC, name + ".png")).save(os.path.join(DST, name + ".png"))
        exported.append(name)

    with open(KT, "w", encoding="utf-8") as f:
        f.write("package pe.vizka.app.ui\n\n")
        f.write("import pe.vizka.app.R\n")
        f.write("import pe.vizka.app.domain.model.PetState\n\n")
        f.write("/**\n")
        f.write(" * ARCHIVO GENERADO por firmware/tools/export_app_assets.py.\n")
        f.write(" * No editar a mano: se sobrescribe.\n")
        f.write(" *\n")
        f.write(" * Los sprites son los MISMOS que muestra el dispositivo. El ancla indica\n")
        f.write(" * donde va la cara sobre cada cuerpo, en pixeles del sprite de 48x48.\n")
        f.write(" */\n")
        f.write("object PetSprites {\n\n")
        f.write("    const val BODY_PX = 48\n\n")
        f.write("    data class Body(val res: Int, val faceX: Int, val faceY: Int)\n\n")
        f.write("    val bodies = listOf(\n")
        for name in BODIES:
            ax, ay = anchors[name]
            f.write(f"        Body(R.drawable.{name}, {ax}, {ay}),\n")
        f.write("    )\n\n")
        f.write("    fun bodyFor(level: Int): Body = bodies[level.coerceIn(0, bodies.lastIndex)]\n\n")
        f.write("    fun faceFor(state: PetState): Int = when (state) {\n")
        for st in STATES:
            enum = st.upper()
            f.write(f"        PetState.{enum} -> R.drawable.expr_{st}\n")
        f.write("    }\n")
        f.write("}\n")

    print(f"{len(exported)} sprites -> {os.path.normpath(DST)}")
    print(f"tabla Kotlin -> {os.path.normpath(KT)}")


if __name__ == "__main__":
    main()
