package dev.cloudeko.orchestrator.tests.state;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.model.Resource;
import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.orchestrator.tests.OrchestratorDeployer;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.DeleteRequest;
import dev.cloudeko.runtime.PlanRequest;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.Provider;
import dev.cloudeko.runtime.ProviderFactory;
import dev.cloudeko.runtime.ReadRequest;
import dev.cloudeko.runtime.ReadResponse;
import dev.cloudeko.runtime.ResourceType;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import dev.cloudeko.runtime.testing.fake.FakeProviderFactory;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class KeyCipherTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final List<String> calls = new ArrayList<>();
  private final FakeProvider fakeArtifacts = new FakeProvider(new ArtifactType(), calls);
  private final FakeProvider fakeBuilds = new FakeProvider(new BuildType(), calls);
  private final FakeProvider fakeSecrets = new FakeProvider(new SecretType(), calls);
  private final FakeProvider fakeWorkloads = new FakeProvider(new WorkloadType(), calls);

  @Test
  void failsToPlanWhenTheProviderOfSecretsEncryptsNoKeys(Vertx vertx, ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    project.copy("weather");
    FakeProvider secrets = fakeSecrets;
    List<ProviderFactory<?, ?, ?>> factories = new ArrayList<>(List.of(new FakeProviderFactory(fakeArtifacts),
        new FakeProviderFactory(fakeBuilds), new FakeProviderFactory(fakeWorkloads)));
    factories.add(new FakeProviderFactory(new Provider<Resource, JsonObject, JsonObject>() {

      @Override
      public ResourceType<Resource, JsonObject, JsonObject> getType() {
        return secrets.getType();
      }

      @Override
      public Future<PlanResponse<JsonObject>> plan(PlanRequest<JsonObject, JsonObject> request) {
        return secrets.plan(request);
      }

      @Override
      public Future<ReadResponse<JsonObject>> read(ReadRequest<JsonObject> request) {
        return secrets.read(request);
      }

      @Override
      public Future<ApplyResponse<JsonObject>> apply(ApplyRequest<JsonObject, JsonObject> request) {
        return secrets.apply(request);
      }

      @Override
      public Future<Void> delete(DeleteRequest<JsonObject> request) {
        return secrets.delete(request);
      }
    }));
    project.edit("cloudeko.yaml", "production: {mode: immutable", "production: {mode: live");
    Application application = orchestrators.deployWith(project, factories);

    Throwable failure = catchThrowable(() -> application.environment("production").plan().update().await(TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage("The provider of secrets cannot encrypt "
        + "keys, and the state needs an encrypted key to digest its resources' keys.");
    assertThat(project.getDataFolder().resolve("environments/production/digest-key.json")).doesNotExist();
  }
}
