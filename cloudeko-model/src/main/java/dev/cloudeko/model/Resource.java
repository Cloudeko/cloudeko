package dev.cloudeko.model;

import dev.cloudeko.model.annotation.Annotation;
import dev.cloudeko.model.annotation.When;
import dev.cloudeko.model.value.AttributeReference;
import dev.cloudeko.model.value.ValueType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A planned part of an application: an address, such as {@code workloads.weather}, and the annotations that describe
 * it. Its attributes are the values that the runtime for its section returns once it exists, each declared with its
 * type. Typed resources, such as {@code Workload}, add the annotations and declare the attributes.
 */
public class Resource {

  private final ResourceAddress address;
  private final List<Annotation> annotations = new ArrayList<>();
  private final Map<String, ValueType> attributes = new LinkedHashMap<>();
  private Location location;

  public Resource(ResourceAddress address) {
    this.address = address;
  }

  public String getSection() {
    return address.getSection();
  }

  public String getName() {
    return address.getName();
  }

  public ResourceAddress getAddress() {
    return address;
  }

  /**
   * Adds an annotation after the others.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Resource annotate(Annotation annotation) {
    annotations.add(annotation);
    return this;
  }

  /**
   * Removes every annotation of a type, such as every ready check, and adds one in their place.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Resource replace(Class<? extends Annotation> type, Annotation annotation) {
    annotations.removeIf(type::isInstance);
    annotations.add(annotation);
    return this;
  }

  /**
   * Removes an annotation.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Resource remove(Annotation annotation) {
    annotations.remove(annotation);
    return this;
  }

  /**
   * @return the annotations, in the order they were added
   */
  public List<Annotation> getAnnotations() {
    return Collections.unmodifiableList(annotations);
  }

  /**
   * Returns the annotations of a type.
   *
   * @return the annotations, in the order they were added
   */
  public <A extends Annotation> List<A> getAnnotations(Class<A> type) {
    return annotations.stream().filter(type::isInstance).map(type::cast).toList();
  }

  /**
   * Returns the first annotation of a type.
   *
   * @return the annotation, or {@code null} when it has none
   */
  public <A extends Annotation> A getAnnotation(Class<A> type) {
    return annotations.stream().filter(type::isInstance).map(type::cast).findFirst().orElse(null);
  }

  /**
   * Declares an attribute that the runtime returns.
   *
   * @return a reference to the attribute, which another resource can read
   */
  public <T> AttributeReference<T> addAttribute(String attribute, ValueType type) {
    attributes.put(attribute, type);
    return new AttributeReference<>(address, attribute, type);
  }

  /**
   * @return the type for each declared attribute, in the order they were declared
   */
  public Map<String, ValueType> getAttributes() {
    return Collections.unmodifiableMap(attributes);
  }

  /**
   * Returns a reference to an attribute, which another resource can read.
   *
   * @return the reference
   * @throws IllegalArgumentException when the resource declares no such attribute
   */
  public <T> AttributeReference<T> getAttribute(String attribute) {
    ValueType type = attributes.get(attribute);
    if (type == null) {
      throw new IllegalArgumentException(address + " has no attribute " + attribute + ".");
    }
    return new AttributeReference<>(address, attribute, type);
  }

  /**
   * @return the selector for the targets it exists for, or {@code null} when it exists for every target
   */
  public Selector getWhen() {
    When when = getAnnotation(When.class);
    return when == null ? null : when.selector();
  }

  /**
   * Makes the resource exist only for the targets that a selector matches.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Resource setWhen(Selector selector) {
    return replace(When.class, new When(selector));
  }

  /**
   * @return where it was written, or {@code null} when it was built in code
   */
  public Location getLocation() {
    return location;
  }

  public Resource setLocation(Location location) {
    this.location = location;
    return this;
  }
}
