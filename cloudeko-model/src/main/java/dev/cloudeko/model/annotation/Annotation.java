package dev.cloudeko.model.annotation;

import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * A fact about a resource, such as its command or its ready check. A resource is its address and its annotations. The
 * runtime for its section reads the annotations it needs.
 */
public interface Annotation {

  /**
   * @return the values it has, which can contain references
   */
  List<Value<?>> getValues();
}
