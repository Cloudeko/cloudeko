package dev.cloudeko.engine.config.internal;

/**
 * An error in the config. Its message starts with the location, such as
 * {@code cloudeko.yaml:12:5: environments.dev has no mode.}
 */
public final class ConfigException extends RuntimeException {

  private final Location location;

  public ConfigException(Location location, String message) {
    super(location + ": " + message);
    this.location = location;
  }

  public Location getLocation() {
    return location;
  }
}
