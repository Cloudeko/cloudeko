package dev.cloudeko.example.weather;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class UnitSystemTest {

  @Test
  void readsTheUnitsOfTheVariable() {
    assertThat(UnitSystem.fromVariable("Imperial")).isEqualTo(UnitSystem.IMPERIAL);
  }

  @Test
  void refusesUnitsItDoesNotKnow() {
    assertThatThrownBy(() -> UnitSystem.fromVariable("kelvin")).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Variable 'WEATHER_UNITS' is 'kelvin', and must be 'metric' or 'imperial'.");
  }
}
