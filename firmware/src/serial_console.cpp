#include "serial_console.h"

#include <Arduino.h>

#include "animation.h"
#include "ble_server.h"
#include "buzzer.h"
#include "command_parser.h"
#include "config.h"
#include "display_manager.h"
#include "feed_button.h"
#include "offline_store.h"
#include "pet_state.h"
#include "power_manager.h"
#include "touch_input.h"

static void printHelp() {
  Serial.println(F("[SER] Comandos:"));
  Serial.println(F("      <estado>          cambia el estado, p.ej. happy"));
  Serial.println(F("      {\"state\":\"sad\"}   JSON igual que el de BLE"));
  Serial.println(F("      status            muestra el estado actual"));
  Serial.println(F("      power             estado de la gestion de energia"));
  Serial.println(F("      beep <melodia>    prueba una melodia del buzzer"));
  Serial.println(F("      mute / unmute     silencia o reactiva el sonido"));
  Serial.println(F("      vol <0-9>         volumen del sonido (se guarda)"));
  Serial.println(F("      rot <grados>      gira la imagen (+ horario; se guarda)"));
  Serial.println(F("      peak <n>          techo del volumen 9, p.ej. peak 12800 (se guarda)"));
  Serial.println(F("      pet               simula una caricia (sin tocar el sensor)"));
  Serial.println(F("      feed              un bocado: igual que pulsar el boton de comer"));
  Serial.println(F("      bite              la animacion de comer, sin pasar por la app"));
  Serial.println(F("      prueba            recorrido de 30 s: comer, debil, muy debil, despedida"));
  Serial.println(F("      dormir            reposo profundo ya (para medir el consumo)"));
  Serial.println(F("      scan              re-escanea el bus I2C"));
  Serial.println(F("      scan <sda> <scl>  escanea en otros pines, ej: scan 4 5"));
  Serial.println(F("      test              prueba de hardware de la pantalla"));
  Serial.println(F("      test <MHz>        idem, reintentando el SPI mas lento"));
  Serial.println(F("      watch             sondeo continuo 30s (caza cables sueltos)"));
  printValidStates();
  buzzerPrintMelodies();
}

// "scan" usa los pines de config.h; "scan 4 5" prueba otros al vuelo.
static bool parseScanPins(const String &line, int &sda, int &scl) {
  sda = PIN_I2C_SDA;
  scl = PIN_I2C_SCL;
  int sp1 = line.indexOf(' ');
  if (sp1 < 0) return true;             // sin argumentos: pines por defecto

  int sp2 = line.indexOf(' ', sp1 + 1);
  if (sp2 < 0) {
    Serial.println(F("[SER] Uso: scan <sda> <scl>   (ej: scan 4 5)"));
    return false;
  }
  sda = line.substring(sp1 + 1, sp2).toInt();
  scl = line.substring(sp2 + 1).toInt();
  return true;
}

// ── Recorrido de prueba ─────────────────────────────────────────────────────
// Lo que aún no se ha visto en una pantalla física, uno detrás de otro y sin
// app: comer, los colores apagados de la debilidad y la despedida. No toca
// nada guardado: la salud vuelve a la que tenía y la despedida no borra
// bocados pendientes (el evento `died` de verdad sí lo hace).
struct DemoStep { uint16_t atMs; const char *msg; };
static const DemoStep DEMO[] = {
  {0,     "1/6 Comer: un manojo entra por la comisura mientras mastica"},
  {1500,  "2/6 Otro bocado encadenado: no debe cortar el manojo en curso"},
  {6000,  "3/6 Debil: colores algo apagados y se mueve menos"},
  {12000, "4/6 Muy debil: casi sin color, apenas se mueve"},
  {18000, "5/6 Despedida: sube y se desvanece, con la melodia farewell"},
  {25000, "6/6 Fin: vuelve a la salud que tenia"},
};
static const uint8_t DEMO_STEPS = sizeof(DEMO) / sizeof(DEMO[0]);
static int8_t        s_demoStep = -1;     // -1 = sin recorrido
static unsigned long s_demoStart = 0;
static int           s_demoHealth = 0;

static void demoTick() {
  if (s_demoStep < 0) return;
  const unsigned long now = millis();
  if (now - s_demoStart < DEMO[s_demoStep].atMs) return;

  Serial.printf("[PRUEBA] %s\n", DEMO[s_demoStep].msg);
  switch (s_demoStep) {
    case 0:
    case 1:
      animationStartBite(now);
      buzzerPlay(Melody::FEED);
      break;
    case 2: g_pet.health = 1; break;
    case 3: g_pet.health = 2; break;
    case 4:
      g_pet.farewellLevel   = g_pet.level;
      g_pet.farewellPending = true;
      buzzerPlay(Melody::FAREWELL);
      break;
    case 5: g_pet.health = s_demoHealth; break;
  }
  g_pet.needsRedraw = true;
  powerNoteActivity();   // que no se atenúe a mitad
  if (++s_demoStep >= DEMO_STEPS) s_demoStep = -1;
}

static void handleLine(String line) {
  line.trim();
  if (line.isEmpty()) return;

  if (line.equalsIgnoreCase("help") || line == "?") {
    printHelp();
    return;
  }

  if (line.equalsIgnoreCase("status")) {
    Serial.printf("[SER] state=%s level=%d xp=%ld ble=%s pantalla=%s\n",
                  g_pet.state.c_str(), g_pet.level, g_pet.xp,
                  g_pet.bleConnected ? "conectado" : "desconectado",
                  displayIsReady() ? "ok" : "ausente");
    buzzerPrintStatus();
    Serial.printf("[SER] tactil=%s boton_comer=%s\n", touchIsPressed() ? "TOCANDO" : "libre",
                  feedIsPressed() ? "PULSADO" : "libre");
    // Cada entrada por separado: si una se lee pulsada sin tocarla, casi
    // siempre es un cable de la protoboard tocando ese pin.
    Serial.printf("[SER]   boot GPIO %d=%s  externo GPIO %d=%s\n",
                  PIN_FEED, PIN_FEED < 0 ? "-" : (digitalRead(PIN_FEED) == LOW ? "PULSADO" : "libre"),
                  PIN_FEED_EXT, PIN_FEED_EXT < 0 ? "-" : (digitalRead(PIN_FEED_EXT) == LOW ? "PULSADO" : "libre"));
    Serial.printf("[SER] ichu=%d hambre=%s\n", g_pet.food, g_pet.hungry ? "si" : "no");
    offlinePrintStatus();
    return;
  }

  // Un bocado sin pasar por la app: la animación de comer y su sonido. Sirve
  // para verla sin móvil, o para saber si un fallo es del BLE o del dibujo.
  if (line.equalsIgnoreCase("bite")) {
    animationStartBite(millis());
    buzzerPlay(Melody::FEED);
    powerNoteActivity();
    Serial.println(F("[SER] Bocado simulado"));
    return;
  }

  if (line.equalsIgnoreCase("prueba")) {
    s_demoHealth = g_pet.health;
    s_demoStart  = millis();
    s_demoStep   = 0;
    Serial.println(F("[PRUEBA] 30 s mirando la pantalla. Si la app manda salud a mitad, manda ella."));
    return;
  }

  if (line.equalsIgnoreCase("dormir")) {
    powerSleepNow();
    return;
  }

  // Igual que pulsar el botón de comer: pide un bocado de ichu a la app por BLE.
  if (line.equalsIgnoreCase("feed")) {
    feedPress();
    return;
  }

  if (line.equalsIgnoreCase("power")) {
    powerPrintStatus();
    return;
  }

  // Simula una caricia de 3 s: sirve para ver la animación sin el sensor, o
  // para saber si un fallo es del cableado del táctil o del dibujo.
  if (line.equalsIgnoreCase("pet")) {
    const unsigned long now = millis();
    if (petElapsedMs(now) == PET_NONE) {
      g_pet.petStartMs = now;
      bleNotifyEvent("pet");   // como el sensor: la app la cuenta
    }
    g_pet.petUntilMs = now + 3000;
    buzzerPlay(Melody::TOUCH);
    powerNoteActivity();
    Serial.println(F("[SER] Caricia simulada (3 s)"));
    return;
  }

  // "rot" muestra el giro de la imagen; "rot 13" la gira 13 grados en sentido
  // horario (negativo, antihorario). Para un módulo montado torcido.
  if (line.startsWith("rot") || line.startsWith("ROT")) {
    int sp = line.indexOf(' ');
    if (sp < 0) {
      Serial.printf("[SER] Giro de la imagen: %d grados\n", displayGetRotation());
      return;
    }
    const long g = line.substring(sp + 1).toInt();
    if (g < -180 || g > 180) {
      Serial.println(F("[SER] Uso: rot <-180..180>  (positivo = horario)"));
      return;
    }
    displaySetRotation((int)g);
    return;
  }

  // "vol" muestra el volumen; "vol 5" lo cambia (0-9).
  if (line.startsWith("vol") || line.startsWith("VOL")) {
    int sp = line.indexOf(' ');
    if (sp < 0) {
      Serial.printf("[SER] Volumen %d/9\n", buzzerGetVolume());
      return;
    }
    const long v = line.substring(sp + 1).toInt();
    if (v < 0 || v > 9) {
      Serial.println(F("[SER] Uso: vol <0-9>"));
      return;
    }
    buzzerSetVolume((uint8_t)v);
    return;
  }

  // "peak" muestra el techo del volumen 9; "peak 12800" lo cambia. Sirve para
  // buscar de oído el límite de cada altavoz sin recompilar.
  if (line.startsWith("peak") || line.startsWith("PEAK")) {
    int sp = line.indexOf(' ');
    if (sp < 0) {
      Serial.printf("[SER] Techo del volumen 9: %u (de fabrica %u, maximo %u)\n",
                    buzzerGetPeak(), (unsigned)AUDIO_PEAK_AMPLITUDE, (unsigned)AUDIO_PEAK_MAX);
      return;
    }
    const long v = line.substring(sp + 1).toInt();
    if (v < 500 || v > AUDIO_PEAK_MAX) {
      Serial.printf("[SER] Uso: peak <500-%u>\n", (unsigned)AUDIO_PEAK_MAX);
      return;
    }
    if (!buzzerSetPeak((uint16_t)v)) {
      Serial.println(F("[SER] Con buzzer piezo no hay techo ajustable: solo con altavoz I2S"));
      return;
    }
    buzzerPlay(Melody::LEVEL_UP);   // para oírlo al momento
    return;
  }

  if (line.equalsIgnoreCase("mute") || line.equalsIgnoreCase("unmute")) {
    buzzerSetMuted(line.equalsIgnoreCase("mute"));
    return;
  }

  // Probar melodias sin depender del movil: el Bluetooth del PC esta apagado,
  // asi que por Serial es la unica forma de oirlas sin montar toda la cadena.
  if (line.startsWith("beep") || line.startsWith("BEEP")) {
    int sp = line.indexOf(' ');
    if (sp < 0) {                       // "beep" a secas: el sonido de nivel
      buzzerPlay(Melody::LEVEL_UP);
      return;
    }
    String arg = line.substring(sp + 1);
    arg.trim();
    Melody m;
    if (!melodyFromName(arg, m)) {
      Serial.printf("[SER] Melodia desconocida: \"%s\"\n", arg.c_str());
      buzzerPrintMelodies();
      return;
    }
    if (buzzerIsMuted()) {
      // Sin este aviso, "beep" contesta como si hubiera sonado y uno se pone a
      // buscar un fallo de cableado que no existe.
      Serial.println(F("[SER] El sonido esta silenciado: escribe 'unmute' primero"));
      return;
    }
    Serial.printf("[SER] Sonando \"%s\"\n", melodyName(m));
    buzzerPlay(m);
    return;
  }

  // "test" prueba la pantalla; "test 10" ademas baja el SPI a 10 MHz para
  // descartar que el cableado no aguante el reloj configurado.
  if (line.startsWith("test") || line.startsWith("TEST")) {
    int sp = line.indexOf(' ');
    uint32_t hz = 0;
    if (sp > 0) {
      const long mhz = line.substring(sp + 1).toInt();
      if (mhz <= 0 || mhz > 80) {
        Serial.println(F("[SER] Uso: test [MHz]   (1-80, ej: test 10)"));
        return;
      }
      hz = (uint32_t)mhz * 1000000UL;
    }
    displayHardwareTest(hz);
    powerNoteActivity();     // que la escalera de ahorro no lo apague al salir
    return;
  }

  if (line.equalsIgnoreCase("watch")) {
    displayWatch(PIN_I2C_SDA, PIN_I2C_SCL);
    g_pet.needsRedraw = true;
    return;
  }

  if (line.startsWith("scan") || line.startsWith("SCAN")) {
    int sda, scl;
    if (!parseScanPins(line, sda, scl)) return;
    displayInit(sda, scl);              // escanea y, si aparece, la deja lista
    g_pet.needsRedraw = true;
    return;
  }

  // Un JSON completo se delega al mismo parser que usa BLE.
  if (line.startsWith("{")) {
    applyStateJson(std::string(line.c_str()), "SER");
    return;
  }

  // Atajo: solo el nombre del estado.
  if (!isValidState(line)) {
    Serial.printf("[SER] Comando o estado desconocido: \"%s\"\n", line.c_str());
    Serial.println(F("      escribe 'help' para ver las opciones"));
    return;
  }

  const String prevState = g_pet.state;
  g_pet.state       = line;
  g_pet.lastEvent   = "";
  g_pet.needsRedraw = true;
  powerNoteActivity();
  buzzerAnnounce(prevState, g_pet.state, g_pet.lastEvent);
  Serial.printf("[SER] state=%s\n", g_pet.state.c_str());
}

// Acumula caracteres hasta encontrar un fin de línea.
void serialConsolePoll() {
  demoTick();
  static String buf;
  while (Serial.available()) {
    char c = (char)Serial.read();
    if (c == '\n' || c == '\r') {
      if (buf.length()) {
        handleLine(buf);
        buf = "";
      }
    } else if (buf.length() < 200) {    // cota de seguridad
      buf += c;
    }
  }
}
