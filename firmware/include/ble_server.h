// ── Vizka · Servidor BLE ──────────────────────────────────────────────────
// El ESP32 actúa como periférico: anuncia el servicio y recibe el JSON de
// estado por una característica de escritura. Ver docs/protocolo-ble.md.
#pragma once

// Arranca NimBLE, publica el servicio GATT y empieza a anunciarse.
void bleInit();

// Vigilante del enlace huérfano: corta una conexión que lleva
// BLE_ORPHAN_TIMEOUT_MS sin escrituras. Llamar desde loop().
void bleTick();

// Avisa a la app de un evento del dispositivo por la característica Evento
// (NOTIFY), p. ej. bleNotifyEvent("feed") -> {"event":"feed"}.
// Devuelve false si no hay móvil conectado y suscrito: nadie lo oiría.
bool bleNotifyEvent(const char *name);

// Igual, con el JSON ya compuesto (p. ej. la sincronización de offline_store).
bool bleNotifyJson(const char *json);
