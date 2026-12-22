package dev.cloudeko.orchestrator.tests.evaluation;

import dev.cloudeko.model.EnvironmentDefinition;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluatorImpl;
import dev.cloudeko.orchestrator.evaluation.ProjectValidator;
import dev.cloudeko.orchestrator.evaluation.ProjectValidatorImpl;
import dev.cloudeko.orchestrator.evaluation.ResolvedValue;
import dev.cloudeko.orchestrator.evaluation.TargetResolver;
import dev.cloudeko.orchestrator.provider.ProviderRegistry;
import dev.cloudeko.orchestrator.provider.ProviderRegistryImpl;
import dev.cloudeko.orchestrator.provider.Section;
import dev.cloudeko.plan.Target;
import dev.cloudeko.runtime.Provider;
import dev.cloudeko.runtime.ResourceType;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.crypto.SecretKey;

public final class ProjectEvaluator {

  private final Project project;
  private final Map<String, Section> sections;

  public ProjectEvaluator(Project project) {
    this.project = project;
    List<ResourceType<?, ?, ?>> types = List.of(new ArtifactType(), new BuildType(), new SecretType(),
        new WorkloadType());
    ProviderRegistry registry = new ProviderRegistryImpl(types.stream()
        .<Provider<?, ?, ?>> map(type -> new FakeProvider(type, new ArrayList<>()))
        .toList());
    registry.connect();
    this.sections = registry.getSections();
  }

  public ProjectValidator getValidator() {
    return new ProjectValidatorImpl(project, sections);
  }

  public TargetResolver resolver(Target target) {
    return new TargetResolver(project, target);
  }

  public KeyEvaluator keys(Target target, SecretKey digestKey) {
    EnvironmentDefinition environment = project.getEnvironments().get(target.getLabels().get("env"));
    return new KeyEvaluatorImpl(project, sections, target, environment == null ? Map.of()
        : environment.values(), digestKey);
  }

  public KeyEvaluator keys(Target target, Map<String, Value<?>> values) {
    return new KeyEvaluatorImpl(project, sections, target, values, null);
  }

  public ResolvedValue resolve(Value<?> value, String path, Target target) {
    return resolver(target).resolve(value, path, null);
  }

  public Object resolveToJson(Value<?> value, String path, Target target) {
    return toJson(resolve(value, path, target));
  }

  private Object toJson(ResolvedValue value) {
    return switch (value) {
      case ResolvedValue.Constant constant -> constant.value();
      case ResolvedValue.Read read -> "${" + read.reference() + "}";
      case ResolvedValue.Joined joined -> new JsonArray(joined.parts().stream().map(this::toJson).toList());
      case ResolvedValue.Sequence items -> new JsonArray(items.items().stream().map(this::toJson).toList());
      case ResolvedValue.Mapping entries -> {
        JsonObject object = new JsonObject();
        entries.entries().forEach((key, entry) -> object.put(key, toJson(entry)));
        yield object;
      }
    };
  }
}
