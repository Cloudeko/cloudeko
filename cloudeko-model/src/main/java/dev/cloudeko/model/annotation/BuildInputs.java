package dev.cloudeko.model.annotation;

import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * The globs for the files that a build reads, relative to its folder: the YAML key {@code inputs}. {@code $DEFAULT}
 * stands for every file under the folder that git tracks, and a glob that starts with {@code !} excludes files.
 */
public record BuildInputs(Value<List<String>> globs) implements Annotation {

  @Override
  public List<Value<?>> getValues() {
    return List.of(globs);
  }
}
