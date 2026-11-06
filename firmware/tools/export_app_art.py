#!/usr/bin/env python3
"""Exporta el arte de la vizcacha a la app Android.

Genera un PNG por cada combinación de etapa y estado, ya compuesto (cuerpo con
su cara), y reescribe `ui/PetSprites.kt` con la tabla que los relaciona.

Así la app enseña EXACTAMENTE la misma mascota que el dispositivo: mismos
dibujos, mismas caras, mismos colores. Antes componía cuerpo + expresión a
mano y los teñía de un color, porque los sprites eran monocromos.

Reutiliza la conversión de import_art.py: si cambias un dibujo, ejecuta primero
import_art.py (firmware) y después este (app).

Uso:  python export_app_art.py
"""
import os
import shutil

from PIL import Image

import import_art as A

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "..", "app", "app", "src", "main", "res", "drawable-nodpi")
KT = os.path.join(HERE, "..", "..", "app", "app", "src", "main", "java", "pe", "vizka",
                  "app", "ui", "PetSprites.kt")

# Estados del protocolo, en el orden de PetState.kt. El parpadeo no se exporta:
# en la app la mascota no parpadea.
STATES = ["idle", "happy", "worried", "sad", "excited", "level_up", "sleepy",
          "disconnected"]


def build():
    """{(etapa, estado): imagen} con el arte ya compuesto."""
    out = {}
    for lvl, name in enumerate(A.STAGES):
        img, al = A.to_cells(os.path.join(A.SRC, name + ".png"), A.N)
        pal = A.pick_palette(img[al], maxn=A.PAL_SIZE - 1 - len(A.EXTRA), thr=34)
        base = A.quantize(img, al, pal)
        pal = pal + list(A.EXTRA.values())
        ex = {k: len(pal) - len(A.EXTRA) + i + 1 for i, k in enumerate(A.EXTRA)}
        face = A.find_face(base, pal)
        if face is None:                      # el huevo: una sola imagen
            out[(lvl, None)] = A.render(base, pal)
            continue
        frames = A.make_faces(base, pal, face, ex)
        for st in STATES:
            out[(lvl, st)] = A.render(frames[st], pal)
    return out


def main():
    os.makedirs(RES, exist_ok=True)
    sprites = build()

    # Borrar los PNG de una exportación anterior evita dejar recursos huérfanos
    # si algún día cambian los nombres.
    for f in os.listdir(RES):
        if f.startswith("vizka_") and f.endswith(".png"):
            os.remove(os.path.join(RES, f))

    nombres = {}
    for (lvl, st), im in sorted(sprites.items(), key=lambda kv: (kv[0][0], str(kv[0][1]))):
        res = f"vizka_{lvl}_{st or 'base'}"
        im.save(os.path.join(RES, res + ".png"))
        nombres[(lvl, st)] = res
    print(f"{len(nombres)} PNG -> {os.path.relpath(RES, HERE)}")

    # ── PetSprites.kt ──
    lineas = []
    for lvl in range(len(A.STAGES)):
        if (lvl, None) in nombres:            # etapa sin cara: el mismo dibujo siempre
            res = nombres[(lvl, None)]
            lineas.append(f"        {lvl} to mapOf(*PetState.entries.map {{ it to R.drawable.{res} }}.toTypedArray()),")
        else:
            pares = ",\n".join(
                f"            PetState.{st.upper()} to R.drawable.{nombres[(lvl, st)]}"
                for st in STATES)
            lineas.append(f"        {lvl} to mapOf(\n{pares},\n        ),")

    with open(KT, "w", encoding="utf-8") as f:
        f.write(f'''package pe.vizka.app.ui

import pe.vizka.app.R
import pe.vizka.app.domain.model.PetState

/**
 * ARCHIVO GENERADO por firmware/tools/export_app_art.py.
 * No editar a mano: se sobrescribe.
 *
 * Los sprites son los MISMOS que muestra el dispositivo: cada combinación de
 * etapa y estado es un dibujo ya compuesto, en color. No hay que superponer
 * cara sobre cuerpo ni teñir nada.
 */
object PetSprites {{

    const val SPRITE_PX = {A.N}

    /** Nombres de las cinco etapas de evolución, por nivel. */
    val stageNames = listOf({", ".join(chr(34) + n + chr(34) for n in ["Huevo", "Cría", "Joven", "Adulto", "Sabio"])})

    val maxLevel = stageNames.lastIndex

    private val sprites: Map<Int, Map<PetState, Int>> = mapOf(
{chr(10).join(lineas)}
    )

    /** Dibujo de esa etapa con esa cara. El nivel se acota al rango válido. */
    fun spriteFor(level: Int, state: PetState): Int =
        sprites.getValue(level.coerceIn(0, maxLevel)).getValue(state)

    fun stageName(level: Int): String = stageNames[level.coerceIn(0, maxLevel)]
}}
''')
    print(f"generado -> {os.path.relpath(KT, HERE)}")


if __name__ == "__main__":
    main()
