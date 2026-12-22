package dev.cloudeko.model.resource;

import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.BuildInputs;
import dev.cloudeko.model.annotation.BuildOutputs;
import dev.cloudeko.model.annotation.Command;
import dev.cloudeko.model.annotation.EnvironmentVariable;
import dev.cloudeko.model.annotation.SearchPath;
import dev.cloudeko.model.annotation.WorkingDirectory;
import dev.cloudeko.model.value.AttributeReference;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueType;
import java.util.List;

/**
 * A command that makes files from project files, in {@code builds}. Its attributes are {@code dir}, the absolute path
 * of its folder, {@code key}, the digest of everything it reads, and {@code digest}, the digest of the files it made.
 */
public class Build extends Resource {

  public Build(String name) {
    super(new ResourceAddress("builds", name));
    addAttribute("dir", ValueType.TEXT);
    addAttribute("key", ValueType.TEXT);
    addAttribute("digest", ValueType.TEXT);
  }

  /**
   * @param dir the project folder it runs in
   */
  public Build setDir(String dir) {
    return setDir(new Literal<>(dir));
  }

  /**
   * @param dir the project folder it runs in
   */
  public Build setDir(Value<String> dir) {
    replace(WorkingDirectory.class, new WorkingDirectory(dir));
    return this;
  }

  public Build setCommand(List<String> command) {
    return setCommand(new Literal<>(command));
  }

  public Build setCommand(Value<List<String>> command) {
    replace(Command.class, new Command(command));
    return this;
  }

  /**
   * @param path the folders put before {@code PATH} for the command
   */
  public Build setPath(List<String> path) {
    return setPath(new Literal<>(path));
  }

  /**
   * @param path the folders put before {@code PATH} for the command
   */
  public Build setPath(Value<List<String>> path) {
    replace(SearchPath.class, new SearchPath(path));
    return this;
  }

  /**
   * Sets an environment variable for the command, and replaces one with the same name.
   */
  public Build setEnv(String name, Value<String> value) {
    getAnnotations(EnvironmentVariable.class).stream()
        .filter(variable -> variable.name().equals(name))
        .forEach(this::remove);
    annotate(new EnvironmentVariable(name, value));
    return this;
  }

  /**
   * @param inputs the globs for the files it reads, relative to its folder, with {@code $DEFAULT} for every file that
   * git tracks, and {@code !} before a glob that excludes files
   */
  public Build setInputs(List<String> inputs) {
    return setInputs(new Literal<>(inputs));
  }

  /**
   * @param inputs the globs for the files it reads, relative to its folder, with {@code $DEFAULT} for every file that
   * git tracks, and {@code !} before a glob that excludes files
   */
  public Build setInputs(Value<List<String>> inputs) {
    replace(BuildInputs.class, new BuildInputs(inputs));
    return this;
  }

  /**
   * @param outputs the globs for the files it makes, relative to its folder
   */
  public Build setOutputs(List<String> outputs) {
    return setOutputs(new Literal<>(outputs));
  }

  /**
   * @param outputs the globs for the files it makes, relative to its folder
   */
  public Build setOutputs(Value<List<String>> outputs) {
    replace(BuildOutputs.class, new BuildOutputs(outputs));
    return this;
  }

  public AttributeReference<String> getDir() {
    return getAttribute("dir");
  }

  public AttributeReference<String> getKey() {
    return getAttribute("key");
  }

  public AttributeReference<String> getDigest() {
    return getAttribute("digest");
  }
}
