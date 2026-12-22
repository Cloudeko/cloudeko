package dev.cloudeko.example.weather;

import java.util.Locale;

enum UnitSystem {

  METRIC("celsius", "kmh"),
  IMPERIAL("fahrenheit", "mph");

  private final String temperature;
  private final String windSpeed;

  UnitSystem(String temperature, String windSpeed) {
    this.temperature = temperature;
    this.windSpeed = windSpeed;
  }

  static UnitSystem fromVariable(String value) {
    try {
      return valueOf(value.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("Variable 'WEATHER_UNITS' is '" + value
          + "', and must be 'metric' or 'imperial'.", e);
    }
  }

  String getTemperature() {
    return temperature;
  }

  String getWindSpeed() {
    return windSpeed;
  }

  @Override
  public String toString() {
    return name().toLowerCase(Locale.ROOT);
  }
}
