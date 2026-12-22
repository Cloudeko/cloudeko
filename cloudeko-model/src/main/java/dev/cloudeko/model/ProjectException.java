package dev.cloudeko.model;

/**
 * An error in a project. When the project was read from a file, the message starts with the location, such as
 * {@code cloudeko.yaml:12:5: environments.dev has no mode.}
 */
public final class ProjectException extends RuntimeException {

  private final Location location;

  public ProjectException(Location location, String message) {
    super(location == null ? message : location + ": " + message);
    this.location = location;
  }

  /**
   * @return where the error is, or {@code null} for a project built in code
   */
  public Location getLocation() {
    return location;
  }
}
