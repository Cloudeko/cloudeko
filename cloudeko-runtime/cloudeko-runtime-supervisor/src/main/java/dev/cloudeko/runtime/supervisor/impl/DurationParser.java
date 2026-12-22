package dev.cloudeko.runtime.supervisor.impl;

import java.time.Duration;

final class DurationParser {

  Duration parse(String duration) {
    String unit = duration.endsWith("ms") ? "ms" : duration.substring(duration.length() - 1);
    long amount = Long.parseLong(duration.substring(0, duration.length() - unit.length()));
    return switch (unit) {
      case "ms" -> Duration.ofMillis(amount);
      case "m" -> Duration.ofMinutes(amount);
      default -> Duration.ofSeconds(amount);
    };
  }
}
