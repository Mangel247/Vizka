# Protocolo BLE Vizka — Fuente única de verdad

> Este documento define el contrato entre la **app Android (cliente/central)** y el
> **firmware ESP32-C3 (servidor/periférico)**. Si cambias algo aquí, hay que
> reflejarlo en `firmware/include/config.h` y en el cliente BLE de la app.
> **No dupliques UUIDs en otro lugar sin actualizar este archivo.**

## Roles

| Dispositivo | Rol BLE |
|---|---|
| ESP32-C3   | Periférico / Servidor GATT (anuncia y expone el servicio) |
| App Android | Central / Cliente (escanea, se conecta y escribe) |

- Sin bonding ni cifrado (decisión de proyecto: simplicidad y fiabilidad en demo).
- Nombre anunciado: **`Vizka`**

## UUIDs

| Elemento | UUID | Propiedades |
|---|---|---|
| Servicio                 | `8e7a1000-0b1c-4f2a-9c3d-1a2b3c4d5e6f` | — |
| Característica **Estado** | `8e7a1001-0b1c-4f2a-9c3d-1a2b3c4d5e6f` | WRITE (app → device) |
| Característica **Evento** | `8e7a1002-0b1c-4f2a-9c3d-1a2b3c4d5e6f` | NOTIFY (device → app) |
| Característica **Voz** | `8e7a1003-0b1c-4f2a-9c3d-1a2b3c4d5e6f` | WRITE sin respuesta (app → device). Solo con altavoz |

## Mensaje app → device (característica Estado, WRITE)

Payload: JSON UTF-8 (una escritura = un mensaje). Longitud recomendada < 180 bytes
para caber en el MTU por defecto sin fragmentación compleja.

```json
{
  "state": "happy",
  "level": 3,
  "xp": 145,
  "event": "level_up",
  "food": 12,
  "hungry": false
}
```

| Campo | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `state` | string | sí | Uno de los estados válidos (ver abajo) |
| `level` | int    | no  | Nivel de evolución (0–4). Default: mantiene el anterior |
| `xp`    | int    | no  | XP acumulado (para barra de progreso). Default: mantiene |
| `event` | string | no  | Evento puntual que dispara animación/sonido especial |
| `food`  | int    | no  | Comida guardada, para el contador. Default: mantiene |
| `hungry`| bool   | no  | Tiene hambre: se muestra con un indicador, no con un estado. Default: mantiene |
| `ack_seq`, `ack_bites` | int | no | Confirma que la app guardó ese lote de bocados sin móvil (ver abajo) |
| `health` | int  | no  | Salud por días sin comer: 0 bien, 1 débil, 2 muy débil. Default: mantiene |

### Estados válidos (`state`)

`idle`, `happy`, `worried`, `sad`, `excited`, `level_up`, `sleepy`, `disconnected`

### Eventos válidos (`event`) — opcional

`level_up`, `goal_reached`, `streak`, `wake`, `fed`, `no_food`, `died`
`pet`

`pet` (desde 2026-12-04): caricia pedida con el botón «Acariciar» de la app,
plan B del sensor táctil. El dispositivo hace la misma reacción que al tocar
el sensor durante 2,5 s y **no** devuelve el evento `pet` (la app ya la contó).
El botón «Dar de comer» de la app no necesita evento nuevo: hace lo mismo que
recibir un `feed` del dispositivo y contesta `fed` / `no_food` / `level_up`.

`died`: murió de abandono. El dispositivo hace la despedida con la etapa que
tenía y después muestra lo que trae el mismo mensaje (el huevo nuevo). Descarta
los bocados sin móvil que tuviera pendientes: eran de la mascota que murió.

`fed` y `no_food` son las respuestas al botón de alimentar (ver abajo). A
diferencia del resto, el firmware no los filtra como repetidos: llegan uno por
pulsación y nunca con el latido.

## Mensaje device → app (característica Evento, NOTIFY)

La app se suscribe al conectarse (descriptor `0x2902`). Una notificación = un
mensaje JSON:

```json
{ "event": "feed" }
```

| Evento | Cuándo |
|---|---|
| `feed` | Un bocado: una pulsación del botón de alimentar, o una repetición con el botón mantenido |
| `sync` | Bocados dados **sin móvil** que la app debe guardar: `{"event":"sync","seq":S,"bites":N}` |
| `pet` | Una caricia en el sensor táctil: **una por caricia**, no por toque (con el dedo apoyado no se repite). No da XP ni comida: la app solo la cuenta para Estadísticas. Sin móvil no se guarda |

### Flujo del botón de alimentar

La comida es **ichu** y se cuenta en manojos (`food` = manojos guardados).

1. El dispositivo **solo avisa**: `{"event":"feed"}` por cada bocado. No sabe
   cuánto ichu hay. Pulsar = un bocado; mantener 2 s = un bocado cada 300 ms.
2. La app le da **un manojo** (10 XP) y contesta con un mensaje de estado
   normal:
   - con evento `fed` si ha comido;
   - con estado y evento `level_up` si además evoluciona;
   - con evento `no_food` si no quedaba ichu.
3. Con `level_up` o `no_food`, el dispositivo **deja de repetir** hasta que se
   suelte el botón: la evolución suena entera y sin ichu no insiste.
4. 6 s después del **último** bocado, la app manda el estado real.

### Sin móvil: el recuerdo del dispositivo

El dispositivo guarda en su memoria interna una **copia** de lo último que le
mandó la app (etapa, XP, ichu, hambre). Al arrancar sin móvil muestra eso, con
cara normal y «sin movil» en el pie, y **se le puede dar de comer** con el ichu
recordado: cada bocado resta un manojo y suma 10 XP allí mismo, y puede
evolucionar. Esos bocados quedan pendientes.

1. Al reconectar (en cuanto la app se suscribe), manda
   `{"event":"sync","seq":S,"bites":N}`. Manda **cuántos bocados**, no cuánta
   XP o ichu tiene: mientras estuvo solo, el paseo del móvil pudo encontrar ichu
   y valores absolutos lo pisarían.
2. La app aplica los bocados nuevos y contesta con su estado y
   `"ack_seq":S,"ack_bites":N`.
3. Solo entonces el dispositivo borra los pendientes y pasa al lote `S + 1`.
   Sin confirmación, reenvía cada 5 s con los bocados acumulados. La app
   recuerda el último lote y cuántos aplicó: un reenvío solo aplica la
   diferencia.

Mientras tenga bocados sin confirmar, el dispositivo **no aplica** la etapa, la
XP ni el ichu que le mande la app (van por detrás de los suyos); sí el estado.

Además, **al conectarse la app manda el estado actual** de inmediato, haya paseo
o no.

Una app anterior a este canal no se suscribe y se conecta igual; un firmware
anterior no expone la característica y la app se conecta igual, sin botón.


## Voz (app → device, característica Voz)

La mascota habla por el altavoz del dispositivo. El móvil sintetiza la frase
(voz aguda y pausada), la pasa a **11 025 Hz mono** y la comprime en **IMA
ADPCM de 4 bits** (dos muestras por byte, la primera en el nibble bajo, índice
inicial 0). Paquetes binarios, little-endian:

| Paquete | Contenido |
|---|---|
| `'S'` | `len` u32 (bytes de ADPCM) · `rate` u16 · `predictor` i16 · `índice` u8 |
| `'D'` | Un trozo de la frase, en orden (MTU − 4 bytes como mucho) |
| `'E'` | Fin: si llegó entera, suena |

- Máximo 40 960 bytes (~7 s): lo que pase se corta en el móvil.
- Una frase incompleta no suena. Una `'S'` nueva descarta la que estuviera
  llegando, y una frase nueva corta la que esté sonando.
- La voz manda sobre las melodías. Mientras habla, la mascota mueve la boca.
- Sin esta característica (OLED o firmware anterior), la app habla por el móvil.
- Durante el envío la app pide conexión rápida (`CONNECTION_PRIORITY_HIGH`) y
  la devuelve a la normal 5 s después. Todas las escrituras de la app van por
  una única cola: un estado no se cuela a mitad de una frase.

## Frecuencia de envío (app)

- Cada **30 s** durante sesión activa (heartbeat).
- **Inmediatamente** ante un cambio de estado relevante (push).
- **Sin paseo**, mientras esté conectada: si en 30 s no ha salido nada, manda
  el estado actual (latido de conexión, `DeviceController`).

### Vigilante del enlace huérfano (dispositivo)

Si la app muere sin cerrar la conexión, Android puede dejar el enlace vivo: el
dispositivo se cree conectado, deja de anunciarse (la app, al volver, no lo
encuentra) y nunca entra en reposo profundo. Por eso el dispositivo **corta la
conexión tras 90 s sin ninguna escritura** y vuelve a anunciarse
(`BLE_ORPHAN_TIMEOUT_MS`). Con el latido de 30 s, una app viva nunca llega a
ese límite.

Una app anterior al latido se conecta igual, pero sin paseo la desconectaría
cada 90 s: hay que actualizar las dos a la vez.
