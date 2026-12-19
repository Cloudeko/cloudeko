package dev.cloudeko.example.weather;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class UnitsTest {

  @Test
  void readsTheUnitsOfTheVariable() {
    assertThat(Units.fromVariable("Imperial")).isEqualTo(Units.IMPERIAL);
  }

  @Test
  void refusesUnitsItDoesNotKnow() {
    assertThatThrownBy(() -> Units.fromVariable("kelvin")).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Variable 'WEATHER_UNITS' is 'kelvin', and must be 'metric' or 'imperial'.");
  }
}
