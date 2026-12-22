package dev.cloudeko.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.model.Project;
import dev.cloudeko.orchestrator.OrchestratorOptions;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.yaml.ProjectReader;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class WeatherProjectTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private static final Path EXAMPLE = Path.of("..", "examples", "weather").toAbsolutePath().normalize();

  private final Project built = new WeatherProject();

  @BeforeEach
  void lockTheProjectBuiltInCode() throws IOException {
    new JsonObject(Files.readString(EXAMPLE.resolve("cloudeko.lock"))).forEach(entry -> built.getArtifactLock().put(
        entry.getKey(), (String) entry.getValue()));
  }

  private OrchestratorOptions options(ProjectFolder folder, OrchestratorDeployer orchestrators,
      ServiceDeployment services) {
    return orchestrators.options(folder, services).setProjectFolder(EXAMPLE.toString());
  }

  private Plan planDev(OrchestratorDeployer orchestrators, OrchestratorOptions options, Project project)
      throws TimeoutException {
    return orchestrators.deploy(options, project).environment("dev").plan().update().await(TIMEOUT);
  }

  @Test
  void plansTheSameChangesAsTheProjectReadFromCloudekoYaml(Vertx vertx, ProjectFolder folder,
      OrchestratorDeployer orchestrators, ServiceDeployment services) throws TimeoutException {
    OrchestratorOptions options = options(folder, orchestrators, services);
    Plan fromYaml = planDev(orchestrators, options, ProjectReader.create(vertx).read(EXAMPLE.toString()).await(
        TIMEOUT));

    Plan fromCode = planDev(orchestrators, options, built);

    assertThat(fromCode.getChanges()).extracting(change -> change.getAddress().toString(), ResourceChange::getAction,
        change -> change.getAfter().fieldNames()).containsExactlyElementsOf(
            fromYaml.getChanges().stream().map(
                change -> tuple(change.getAddress().toString(), change.getAction(), change
                    .getAfter().fieldNames()))
                .toList());
    assertThat(fromCode.getChanges()).extracting(ResourceChange::toJson).containsExactlyElementsOf(fromYaml
        .getChanges().stream().map(ResourceChange::toJson).toList());
    assertThat(fromCode.getChanges()).extracting(change -> change.getAddress().toString()).doesNotContain(
        "secrets.favourites-password").contains("workloads.state", "workloads.pubsub", "artifacts.proxy-config");
  }

  @Test
  void validatesForEveryTargetAndEnvironment(ProjectFolder folder, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    orchestrators.deploy(options(folder, orchestrators, services), built).validate().await(TIMEOUT);
  }
}
