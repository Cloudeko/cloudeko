package dev.cloudeko.model.annotation;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * A resource that a workload comes after without reading any of its attributes: an entry in the YAML key
 * {@code wait_for}.
 */
public record WaitFor(ResourceAddress address) implements Annotation {

  @Override
  public List<Value<?>> getValues() {
    return List.of();
  }
}
