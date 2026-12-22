package dev.cloudeko.runtime.local;

import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.annotation.Annotation;
import dev.cloudeko.model.annotation.BuildInputs;
import dev.cloudeko.model.annotation.BuildOutputs;
import dev.cloudeko.model.annotation.Command;
import dev.cloudeko.model.annotation.EnvironmentVariable;
import dev.cloudeko.model.annotation.SearchPath;
import dev.cloudeko.model.annotation.WorkingDirectory;
import dev.cloudeko.model.resource.Build;
import dev.cloudeko.model.value.ValueMap;
import dev.cloudeko.runtime.KeyReader;
import dev.cloudeko.runtime.ResourceType;
import io.vertx.core.json.JsonObject;
import java.util.List;
import java.util.Set;

/**
 * The resource type of the section {@code builds}. A build has a {@link WorkingDirectory}, a {@link Command}, and
 * {@link BuildOutputs}. It can also have a {@link SearchPath}, {@link EnvironmentVariable}s, and {@link BuildInputs}.
 */
public final class BuildType implements ResourceType<Build, BuildSpecification, BuildStatus> {

  /**
   * The glob in {@code inputs} that stands for every file below the build folder that git tracks. A build without
   * {@code inputs} has only this glob.
   */
  public static final String DEFAULT_INPUTS = "$DEFAULT";

  @Override
  public String getSection() {
    return "builds";
  }

  @Override
  public Class<Build> getResourceClass() {
    return Build.class;
  }

  @Override
  public Set<String> getSensitive() {
    return Set.of();
  }

  @Override
  public BuildSpecification specify(Build build, KeyReader reader) {
    WorkingDirectory dir = require(build, WorkingDirectory.class, "dir");
    Command command = require(build, Command.class, "command");
    BuildOutputs outputs = require(build, BuildOutputs.class, "outputs");
    List<String> arguments = reader.textList("command", command.arguments());
    List<String> globs = reader.textList("outputs", outputs.globs());
    requireEntries(build, "outputs", globs);
    requireEntries(build, "command", arguments);
    ValueMap<String> env = new ValueMap<>();
    build.getAnnotations(EnvironmentVariable.class).forEach(variable -> env.put(variable.name(), variable.value()));
    SearchPath path = build.getAnnotation(SearchPath.class);
    BuildInputs inputs = build.getAnnotation(BuildInputs.class);
    return new BuildSpecification().setDir(reader.text("dir", dir.path()))
        .setCommand(arguments)
        .setPath(path == null ? List.of() : reader.textList("path", path.folders()))
        .setEnv(reader.textMap("env", env))
        .setInputs(inputs == null ? List.of(DEFAULT_INPUTS) : reader.textList("inputs", inputs.globs()))
        .setOutputs(globs);
  }

  private <A extends Annotation> A require(Build build, Class<A> type, String key) {
    A annotation = build.getAnnotation(type);
    if (annotation == null) {
      throw new ProjectException(build.getLocation(), build.getAddress() + " has no " + key + ".");
    }
    return annotation;
  }

  private void requireEntries(Build build, String key, List<String> list) {
    if (list != null && list.isEmpty()) {
      throw new ProjectException(build.getLocation(), build.getAddress() + "." + key + " is empty.");
    }
  }

  @Override
  public BuildStatus attributesFromJson(JsonObject json) {
    return new BuildStatus(json);
  }

  @Override
  public JsonObject toJson(BuildStatus attributes) {
    return attributes.toJson();
  }
}
