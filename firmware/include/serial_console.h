// ── Vizka · Consola de pruebas por Serial ─────────────────────────────────
// Permite manejar el firmware sin el móvil durante el desarrollo. Escribe
// 'help' en el Monitor Serial para ver los comandos.
#pragma once

// Lee el puerto Serial y ejecuta las líneas completas que vayan llegando.
// Llamar desde loop(); no bloquea si no hay datos.
void serialConsolePoll();
