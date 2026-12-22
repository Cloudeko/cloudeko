package dev.cloudeko.model.resource;

import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.Description;
import dev.cloudeko.model.value.AttributeReference;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueType;

/**
 * A secret value, in {@code secrets}. Its attribute {@code value} is sensitive: only the files of a workload that
 * reads it contain it.
 */
public class Secret extends Resource {

  public Secret(String name) {
    super(new ResourceAddress("secrets", name));
    addAttribute("value", ValueType.TEXT);
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public Secret setDescription(String description) {
    return setDescription(new Literal<>(description));
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public Secret setDescription(Value<String> description) {
    replace(Description.class, new Description(description));
    return this;
  }

  public AttributeReference<String> getValue() {
    return getAttribute("value");
  }
}
