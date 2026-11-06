// ── Vizka · Parser de comandos ────────────────────────────────────────────
// Único punto donde se interpreta el JSON del protocolo. Lo usan tanto el
// servidor BLE como la consola Serial, para que ambos caminos sean idénticos.
#pragma once

#include <string>

// Aplica un mensaje JSON al estado global. `src` identifica el origen en los
// logs ("BLE" o "SER"). Devuelve false si el JSON no se pudo interpretar.
bool applyStateJson(const std::string &json, const char *src);
