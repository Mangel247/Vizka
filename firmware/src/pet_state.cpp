#include "pet_state.h"

PetState g_pet;

static const char *VALID_STATES[] = {
    "idle", "happy", "worried", "sad", "excited", "level_up", "sleepy", "disconnected"};
static const size_t VALID_STATES_N = sizeof(VALID_STATES) / sizeof(VALID_STATES[0]);

bool isValidState(const String &s) {
  for (size_t i = 0; i < VALID_STATES_N; i++) {
    if (s.equals(VALID_STATES[i])) return true;
  }
  return false;
}

void printValidStates() {
  Serial.print(F("      estados: "));
  for (size_t i = 0; i < VALID_STATES_N; i++) {
    Serial.print(VALID_STATES[i]);
    if (i + 1 < VALID_STATES_N) Serial.print(F(", "));
  }
  Serial.println();
}
