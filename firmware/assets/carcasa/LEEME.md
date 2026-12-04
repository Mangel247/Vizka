# Carcasa «madriguera» — piezas, impresión y montaje

Roca de 78 × 78 × 75 mm generada a partir del modelo de Tripo
(`tripo/stone_cave_3d_model.obj`) por `firmware/tools/carcasa/build_case.py`.
Todo lo que sigue sale de ese script: para cambiar una medida, se edita el
parámetro y se vuelve a generar. Nunca se tocan los STL a mano.

```bash
# desde firmware/tools/carcasa/
blender --background --factory-startup --python build_case.py -- ../../assets/carcasa/tripo/stone_cave_3d_model.obj ../../assets/carcasa/salida
blender --background --factory-startup --python render_montaje.py -- ../../assets/carcasa/salida
```

## Piezas (`salida/`)

| STL | Medida | Imprimir |
|---|---|---|
| `carcasa_roca.stl` | 77.8 × 78.5 × 74.7 | De pie sobre su borde abierto, con soportes en árbol (la ventana y el techo interior) |
| `carcasa_base.stl` | 79.6 × 79.6 × 13 | Plana, con los alojamientos hacia arriba, sin soportes |
| `carcasa_pletina.stl` | 44 × 4 × 8 | Tumbada, sin soportes |

PLA, 0.2 mm, 3 perímetros y 15 % de relleno: unos 33 g en total.

**La base** es una placa lisa de 3 mm con el contorno de la roca suavizado y
el canto achaflanado; la roca apoya encima sin cambios. Lleva:

- **Alojamiento de la batería**: caja abierta por arriba de 34.6 × 7.4 por
  dentro y 10 de alto. La 603450 (34 × 6) entra de pie con holgura para la
  cinta.
- **Cuna del cargador**: rebaje de 20.2 × 15.4 con paredes por tres lados; el
  lado del USB-C queda abierto hacia la pared. La placa apoya en un reborde y
  debajo queda hueco para las patas del conector.
- **Avellanados por debajo** para las cabezas de los tornillos: la base apoya
  plana en la mesa.

## Dónde va cada cosa (vista de frente)

- **Pantalla GC9A01**: detrás de la boca de la cueva (ventana de Ø33 a 34 mm de
  altura). La placa entra en su bolsillo y la **pletina** la sujeta por detrás
  con 2 tornillos M2 a ±21.2 mm.
- **TTP223 (caricia)**: en la frente de la roca, sobre la ventana, a 60 mm de
  altura. La pared ahí baja a 1.5 mm siguiendo la forma de la roca: por fuera
  no se ve nada. Pegar el sensor, con la cara del electrodo hacia fuera, con
  cinta de doble cara contra la pared interior del rebaje.
- **Botón de comer**: costado derecho, a 22 mm. Un **pulsador 12 × 12 con tapa
  redonda** (se compra así): la tapa asoma 2.5 mm por un agujero de Ø12.8 y el
  cuerpo se pega por dentro a un asiento plano y fino alrededor del agujero. Ya
  no hay cuna maciza, piedrita ni portapulsador.
- **Altavoz**: costado izquierdo, detrás de las 5 ranuras.
- **MAX98357A**: tumbado sobre la base, a la derecha y delante (x 0.5–18.3,
  y −13.5–5.8), con la bornera del altavoz hacia la derecha. Cabe entre el
  poste delantero derecho y el botón; pegarlo con cinta de doble cara.
- **USB-C del TP4056**: costado izquierdo, abajo (z ≈ 8.7). La placa va sobre el
  pedestal de la base con el conector asomando por el hueco.
- **Batería 603450**: de pie contra la pared trasera, dentro del tope en U de la
  base. Asegurar con cinta.
- **ESP32-C3**: en el hueco libre entre la pantalla y la batería; va con cables,
  sin soporte fijo.

Vistas con cada pieza en su sitio: `salida/montaje_lado.png` y
`salida/montaje_frente.png` (`tools/carcasa/render_montaje.py`, después de
`build_case.py`).

## Montaje

1. Pantalla en su bolsillo, pletina, 2 × M2×8.
2. Botón de comer, desde dentro:
   1. Suelda los cables a dos patas del **pulsador 12 × 12** que estén en
      lados opuestos (las del mismo lado ya están unidas por dentro).
   2. Pon la **tapa roja** en el vástago y mete el pulsador desde dentro, con
      la tapa por el agujero, hasta que el cuerpo apoye plano en el asiento.
   3. Pégalo con **silicona caliente** rodeando el cuerpo y llegando a la
      pared, no solo por la cara: al apretar, el botón empuja el pulsador hacia
      dentro, y lo que lo sujeta es la silicona de los lados.
   4. Aprieta la tapa desde fuera: debe hacer clic sin rozar el agujero.
3. TTP223, altavoz y C3 pegados en su sitio; cableado según
   `docs/conexiones-hardware.md` (soldado, no protoboard).
4. Batería en su alojamiento y TP4056 en su cuna, con el USB-C hacia el lado
   abierto. Cerrar con 4 × M2×8 desde abajo, que entran en los 4 postes
   interiores de la roca (no en el reborde exterior: es demasiado fino).

Tornillería total: **6 × M2×8** autorroscantes para plástico, cabeza plana o redonda
(los agujeros guía son de 1.8 mm; en ferretería: «tornillo autorroscante 2 × 8 mm»).

## Medidas supuestas — confirmar antes de imprimir

Las de catálogo; si la pieza real difiere, cambiar el parámetro en
`build_case.py` y regenerar:

| Componente | Supuesto | Parámetro |
|---|---|---|
| Placa de la GC9A01 (7 pines) | 38 mm, grosor 3.2 | `TFT_PCB_W`, `TFT_T` |
| TTP223 | placa 15 × 11 (bolsillo 31 × 18) | `TOUCH_PAD` |
| Altavoz | Ø ≤ 28 mm | `SPEAKER_Z` |
| Batería | **confirmada**: 603450, 34 × 6 × 52 (se reserva 7 de fondo) | `BAT` |
| TP4056 USB-C | **confirmado**: compacto 20 × 15, 5 de alto con el conector | `TP4056` |
| Pulsador | 12 × 12, cuerpo 3.6 (12 × 12 × 7.3 con vástago) | `SWITCH` |
| Tapa del pulsador | **medir**: Ø12, lo alto a 6.7 sobre la cara del cuerpo | `CAP_D`, `CAP_TOP` |

## Herramientas de revisión (`firmware/tools/carcasa/`)

- `check_fit.py -- salida/revision/hueco.stl <z> [x0 x1 y0 y1]` — mapa del hueco a una altura y choques de un rectángulo.
- `probe_holes.py -- salida/carcasa_roca.stl` — confirma que ranuras, USB, botón y ventana atraviesan la pared.
- `mesh_info.py -- <stl>` — medidas, volumen y piezas sueltas.
- `inspect_model.py`, `slab_map.py`, `measure_slices.py` — para estudiar un modelo nuevo de Tripo.
