# Especificación de sprites — Vizka

Guía para dibujar el arte de la mascota. **Respeta los tamaños y nombres**: el
conversor a código depende de ellos.

---

## 1. Reglas técnicas (no negociables)

La pantalla es un OLED monocromo de **128×64 px**. No hay grises ni color:
cada píxel está **encendido o apagado**.

| Regla | Valor |
|---|---|
| Formato de archivo | **PNG** |
| Colores | **Solo 2**: negro puro `#000000` y blanco puro `#FFFFFF` |
| Antialiasing | **Desactivado** (bordes duros, nada de difuminado) |
| Píxel encendido | El **negro** del PNG se dibuja como píxel iluminado |
| Fondo | Blanco (o transparente) = píxel apagado |

> ⚠️ **Nada de degradados, sombras suaves ni opacidad parcial.** El conversor
> redondea cualquier tono intermedio y el resultado sale sucio. Dibuja con el
> lápiz a 1 px, sin herramientas de suavizado.

**Herramientas recomendadas:** [Piskel](https://www.piskelapp.com) (web, gratis)
o Aseprite. En ambos, desactiva el antialiasing del lápiz.

---

## 2. Arquitectura composable

No dibujas 40 combinaciones. Dibujas **cuerpos** y **expresiones** por separado,
y el firmware las superpone:

```
   cuerpo (nivel)      +    expresión (estado)   =   lo que se ve
   ┌──────────┐             ┌────────┐               ┌──────────┐
   │  ▄▄▄▄▄▄  │             │ ^    ^ │               │  ▄▄▄▄▄▄  │
   │ █      █ │      +      │   ◡    │       =       │ █ ^  ^ █ │
   │ █      █ │             └────────┘               │ █  ◡   █ │
   │  ▀▀▀▀▀▀  │                                      │  ▀▀▀▀▀▀  │
   └──────────┘                                      └──────────┘
    adulto.png              expr_happy.png            adulto feliz
```

Así, añadir un estado nuevo cuesta **1 dibujo**, no 5.

---

## 3. Lo que tienes que dibujar

### 3.1 Cuerpos — 5 archivos, 48×48 px

Un lienzo de **48×48** por cada nivel de evolución. **Deja libre la zona de la
cara**: ahí se superpondrá la expresión. Dibuja el contorno, cuerpo, brazos,
detalles… todo menos ojos y boca.

| Archivo | Nivel | XP | Idea |
|---|---|---|---|
| `body_0_huevo.png`  | Huevo  | 0–50    | Un huevo con grietas. La "cara" va en el centro |
| `body_1_cria.png`   | Cría   | 51–150  | Recién salido, pequeño, orejas o antenas |
| `body_2_joven.png`  | Joven  | 151–400 | Más alto, con brazos definidos |
| `body_3_adulto.png` | Adulto | 401–800 | Silueta completa, algún accesorio |
| `body_4_sabio.png`  | Sabio  | 801+    | Barba, gorro, birrete… algo que denote sabiduría |

**Importante:** apunta para cada cuerpo en qué coordenada (x, y) queda la
esquina superior izquierda del hueco de la cara. Me lo pasas y lo meto en el
código. Ejemplo: *"en el huevo la cara empieza en (12, 18)"*.

### 3.2 Expresiones — 8 archivos, 20×12 px

Solo **ojos y boca** sobre un lienzo de **20×12** con fondo blanco.

> Se redujo de 24×14 a 20×12 tras probarlo en hardware: con 24 px de ancho la
> cara no cabía dentro de la cabeza sin desbordarla.

| Archivo | Estado | Qué transmite |
|---|---|---|
| `expr_idle.png`         | `idle`         | Neutral, ojos abiertos normales |
| `expr_happy.png`        | `happy`        | Ojos curvados hacia arriba, sonrisa |
| `expr_worried.png`      | `worried`      | Cejas inclinadas, boca ondulada |
| `expr_sad.png`          | `sad`          | Ojos caídos, boca hacia abajo, quizá una lágrima |
| `expr_excited.png`      | `excited`      | Ojos como estrellas o muy abiertos, boca grande |
| `expr_level_up.png`     | `level_up`     | Triunfal, ojos cerrados de alegría |
| `expr_sleepy.png`       | `sleepy`       | Ojos cerrados (líneas), quizá una "z" |
| `expr_disconnected.png` | `disconnected` | Ojos en espiral o en "x", desconcierto |

### 3.3 Segundo frame — opcional pero recomendado

Para que la mascota **parezca viva** conviene un segundo frame de la expresión,
que el firmware alterna cada ~500 ms. Nómbralos con sufijo `_1`:

```
expr_idle.png      ← frame 0 (obligatorio)
expr_idle_1.png    ← frame 1 (opcional)
```

Suele bastar con un cambio mínimo: ojos cerrados para simular un parpadeo, o la
boca ligeramente distinta. **Empieza por los frames 0 de los 8 estados**; los
frames 1 se añaden después sin tocar nada del resto.

Si un estado no tiene frame 1, el firmware lo muestra estático y ya está.

---

## 4. Dónde guardarlos

```
firmware/assets/sprites/
├── body_0_huevo.png
├── body_1_cria.png
├── ...
├── expr_idle.png
├── expr_happy.png
└── ...
```

Conversión a arrays de C:

```bash
python firmware/tools/build_sprites.py
```

Eso regenera `firmware/include/sprites.h`. **No hay que tocar código.**
Para revisarlos ampliados antes: `python firmware/tools/preview_sprites.py`.

Hay una versión de referencia ya generada por código en
`firmware/tools/gen_sprites.py`; tus PNG la sustituyen sin más.

---

## 5. Layout en pantalla (referencia)

```
 ┌────────────────────────────────────────┐ 0
 │ Lv3                              BLE*  │  barra superior (8 px)
 │            ┌──────────┐                │
 │            │          │                │
 │            │  cuerpo  │                │  zona de la mascota
 │            │  48×48   │                │  (y = 10 … 58)
 │            │          │                │
 │            └──────────┘                │
 │ ▓▓▓▓▓▓▓▓▓░░░░░░░░░░░░░░░░░░░░░░░░░░░░░ │  barra de XP (4 px)
 └────────────────────────────────────────┘ 63
 0                                       127
```

El cuerpo va **centrado horizontalmente** (x = 40 … 88).

---

## 6. Orden sugerido para dibujar

No hace falta entregarlo todo de golpe. Este orden permite ir probando:

1. **`body_0_huevo.png`** + **`expr_idle.png`** → con eso ya monto el motor y lo ves funcionando
2. El resto de las 8 expresiones → los 8 estados quedan operativos
3. Los otros 4 cuerpos → la progresión de niveles
4. Los frames `_1` → animación

Con los **dos primeros archivos** ya puedo integrar el motor de animaciones
completo. Todo lo demás entra sin cambios estructurales.
