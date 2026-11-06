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
| `carcasa_piedra_boton.stl` | 13 × 13 × 6.9 | Con la pestaña abajo, sin soportes |
| `carcasa_portapulsador.stl` | Ø18 × 17 | Con el collar abajo, sin soportes |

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
- **Botón de comer**: costado derecho, a 22 mm. La **piedrita** asoma por el
  agujero y empuja el pulsador 6 × 6 de la cuna interior (pegarlo ahí).
- **Altavoz**: costado izquierdo, detrás de las 5 ranuras.
- **MAX98357A**: tumbado sobre la base, a la derecha y delante (x 0.5–18.3,
  y −13.5–5.8), con la bornera del altavoz hacia la derecha. Cabe entre el
  poste delantero derecho y la cuna del botón; pegarlo con cinta de doble cara.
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
2. Botón de comer, desde dentro y en este orden:
   1. La **piedrita** entra por el taladro de la cuna, con la cúpula hacia
      fuera, hasta que asoma por el agujero exterior. Desde fuera no entra: su
      reborde es más ancho que el agujero, y es lo que impide que se salga.
   2. Suelda los cables a las patas del **pulsador** y mételo en el bolsillo del
      **portapulsador**, con el botón hacia el agujero pequeño y las patas por
      los cuatro agujeros del fondo.
   3. Empuja el portapulsador por el mismo taladro hasta que el collar apoye en
      la cara de la cuna, y fíjalo con una gota de pegamento. El collar fija la
      profundidad: la piedra queda con su recorrido justo, sin ajustar nada.
   4. Aprieta la piedrita desde fuera: debe hacer clic.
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
| Pulsador | 6 × 6, cuerpo 3.5, vástago 1.5 | `SWITCH` |

## Herramientas de revisión (`firmware/tools/carcasa/`)

- `check_fit.py -- salida/revision/hueco.stl <z> [x0 x1 y0 y1]` — mapa del hueco a una altura y choques de un rectángulo.
- `probe_holes.py -- salida/carcasa_roca.stl` — confirma que ranuras, USB, botón y ventana atraviesan la pared.
- `mesh_info.py -- <stl>` — medidas, volumen y piezas sueltas.
- `inspect_model.py`, `slab_map.py`, `measure_slices.py` — para estudiar un modelo nuevo de Tripo.
