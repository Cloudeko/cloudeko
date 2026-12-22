package dev.cloudeko.model;

import io.vertx.codegen.annotations.DataObject;
import java.io.Serializable;
import java.util.Objects;

/**
 * The address of a resource: its section and name, such as {@code workloads.weather}. In JSON it is that text. The
 * constructor that parses text throws {@link IllegalArgumentException} when the text is not an address.
 */
@DataObject
public final class ResourceAddress implements Serializable {

  private final String section;
  private final String name;

  public ResourceAddress(String section, String name) {
    this.section = Objects.requireNonNull(section, "section");
    this.name = Objects.requireNonNull(name, "name");
  }

  public ResourceAddress(String address) {
    int dot = address.indexOf('.');
    if (dot <= 0 || dot == address.length() - 1 || address.indexOf('.', dot + 1) >= 0) {
      throw new IllegalArgumentException(address + " is not a resource address. An address is <SECTION>.<NAME>.");
    }
    this.section = address.substring(0, dot);
    this.name = address.substring(dot + 1);
  }

  public String getSection() {
    return section;
  }

  public String getName() {
    return name;
  }

  public String toJson() {
    return toString();
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof ResourceAddress address && section.equals(address.section) && name.equals(address.name);
  }

  @Override
  public int hashCode() {
    return Objects.hash(section, name);
  }

  @Override
  public String toString() {
    return section + "." + name;
  }
}
