package dev.cloudeko.server.tests;

import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.Target;
import io.vertx.core.Future;
import java.util.List;

final class TestApplication implements Application {

  private final List<TestEnvironment> environments;

  TestApplication(TestEnvironment... environments) {
    this.environments = List.of(environments);
  }

  @Override
  public String getName() {
    return "weather";
  }

  @Override
  public String getVersion() {
    return "1.0.0";
  }

  @Override
  public List<Target> getTargets() {
    throw new UnsupportedOperationException();
  }

  @Override
  public Future<Void> validate() {
    throw new UnsupportedOperationException();
  }

  @Override
  public Environment environment(String name) {
    return environments.stream()
        .filter(environment -> environment.getName().equals(name))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("The project has no environment " + name + "."));
  }

  @Override
  public List<Environment> environments() {
    return List.copyOf(environments);
  }

  @Override
  public Future<ArtifactLock> lock() {
    throw new UnsupportedOperationException();
  }
}
