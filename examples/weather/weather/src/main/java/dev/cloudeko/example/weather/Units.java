package dev.cloudeko.example.weather;

import java.util.Locale;

/**
 * The units the service reports the weather in, with the names Open-Meteo gives them.
 */
enum Units {

  METRIC("celsius", "kmh"),
  IMPERIAL("fahrenheit", "mph");

  private final String temperature;
  private final String windSpeed;

  Units(String temperature, String windSpeed) {
    this.temperature = temperature;
    this.windSpeed = windSpeed;
  }

  /**
   * @param value the variable {@code WEATHER_UNITS}: {@code metric} or {@code imperial}
   * @return the units the value names
   * @throws IllegalArgumentException when the value names no units
   */
  static Units fromVariable(String value) {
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
