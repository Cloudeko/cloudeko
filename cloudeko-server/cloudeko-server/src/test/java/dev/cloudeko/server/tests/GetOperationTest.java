package dev.cloudeko.server.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.server.OrchestratorServer;
import dev.cloudeko.server.api.v1.GetOperationRequest;
import dev.cloudeko.server.api.v1.InstallUpdateRequest;
import dev.cloudeko.server.api.v1.Operation;
import dev.cloudeko.server.api.v1.OperationState;
import dev.cloudeko.server.api.v1.OrchestratorServiceGrpcClient;
import dev.cloudeko.server.api.v1.RollbackUpdateRequest;
import dev.cloudeko.server.tests.JsonClient.JsonResponse;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.GrpcClient;
import io.vertx.grpc.client.InvalidStatusException;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.junit5.VertxExtension;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class GetOperationTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final TestEnvironment environment = new TestEnvironment("production");
  private final ResourceChange replacement = new ResourceChange().setAction(ChangeAction.REPLACE).setAddress(
      new ResourceAddress("workloads", "weather"));
  private OrchestratorServiceGrpcClient client;
  private JsonClient json;
  private Handler<Progress> progress;
  private String id;

  @BeforeEach
  void startInstall(Vertx vertx, @TempDir Path folder) throws TimeoutException {
    Path socket = folder.resolve("cloudeko.sock");
    vertx.deployVerticle(OrchestratorServer.create(new TestApplication(environment), socket.toString())).await(TIMEOUT);
    client = OrchestratorServiceGrpcClient.create(GrpcClient.client(vertx), SocketAddress.domainSocketAddress(socket
        .toString()));
    json = new JsonClient(vertx, socket);
    progress = environment.getProgressHandlers().getFirst();
    environment.setPlan(Future.succeededFuture(new Plan()));
    id = client
        .installUpdate(
            InstallUpdateRequest.newBuilder().setEnvironment("production").setName("weather").setVersion("1.2.0").build())
        .await(
            TIMEOUT)
        .getId();
  }

  private Operation getOperation(String id) throws TimeoutException {
    return client.getOperation(GetOperationRequest.newBuilder().setEnvironment("production").setId(id).build()).await(TIMEOUT);
  }

  @Test
  void runsUntilTheApplyEnds() throws TimeoutException {
    assertThat(getOperation(id)).isEqualTo(Operation.newBuilder()
        .setId(id)
        .setState(OperationState.OPERATION_STATE_RUNNING)
        .build());
  }

  @Test
  void givesTheResourceThatTheApplyChanges() throws TimeoutException {
    progress.handle(new Progress.ChangeStarted(replacement));

    assertThat(getOperation(id).getResource()).isEqualTo("workloads.weather");
  }

  @Test
  void givesNoResourceBetweenResources() throws TimeoutException {
    progress.handle(new Progress.ChangeStarted(replacement));
    progress.handle(new Progress.ChangeFinished(replacement, Duration.ofMillis(100), null));

    Operation operation = getOperation(id);

    assertThat(operation.getResource()).isEmpty();
    assertThat(operation.getState()).isEqualTo(OperationState.OPERATION_STATE_RUNNING);
  }

  @Test
  void keepsTheResourceThroughTheOtherProgressOfTheEnvironment() throws TimeoutException {
    progress.handle(new Progress.ChangeStarted(replacement));

    progress.handle(new Progress.PlanStarted("production"));
    progress.handle(new Progress.OperationFailed(new IllegalStateException("a plan failed"), Duration.ofMillis(5)));

    assertThat(getOperation(id).getResource()).isEqualTo("workloads.weather");
  }

  @Test
  void succeedsOnceTheApplySucceeds() throws TimeoutException {
    progress.handle(new Progress.ChangeStarted(replacement));

    environment.getApply().complete(new ApplyResult().setSerial(8));

    assertThat(getOperation(id)).isEqualTo(Operation.newBuilder()
        .setId(id)
        .setState(OperationState.OPERATION_STATE_SUCCEEDED)
        .build());
  }

  @Test
  void failsWithTheErrorOfTheApply() throws TimeoutException {
    progress.handle(new Progress.ChangeStarted(replacement));

    environment.getApply().fail(new IllegalStateException("workloads.weather: the process exited with 1."));

    assertThat(getOperation(id)).isEqualTo(Operation.newBuilder()
        .setId(id)
        .setState(OperationState.OPERATION_STATE_FAILED)
        .setError("workloads.weather: the process exited with 1.")
        .build());
  }

  @Test
  void keepsAFinishedOperationWhenTheEnvironmentAppliesByItself() throws TimeoutException {
    environment.getApply().complete(new ApplyResult());

    progress.handle(new Progress.ChangeStarted(replacement));

    assertThat(getOperation(id).getResource()).isEmpty();
    assertThat(getOperation(id).getState()).isEqualTo(OperationState.OPERATION_STATE_SUCCEEDED);
  }

  @Test
  void keepsTheResourceOfARunningOperationWhenALaterOneFails() throws TimeoutException {
    String later = client
        .installUpdate(InstallUpdateRequest.newBuilder().setEnvironment("production").setName("weather").setVersion("1.3.0")
            .build())
        .await(TIMEOUT).getId();
    environment.getApply().fail(new IllegalStateException("Another apply holds the lock of the state."));

    progress.handle(new Progress.ChangeStarted(replacement));

    assertThat(getOperation(id).getResource()).isEqualTo("workloads.weather");
    assertThat(getOperation(later).getState()).isEqualTo(OperationState.OPERATION_STATE_FAILED);
    assertThat(getOperation(later).getResource()).isEmpty();
  }

  @Test
  void givesTheResourceToTheNextOperationOnceTheFirstEnds() throws TimeoutException {
    environment.getApply().complete(new ApplyResult());
    String next = client
        .installUpdate(InstallUpdateRequest.newBuilder().setEnvironment("production").setName("weather").setVersion("1.3.0")
            .build())
        .await(TIMEOUT).getId();

    progress.handle(new Progress.ChangeStarted(replacement));

    assertThat(getOperation(next).getResource()).isEqualTo("workloads.weather");
    assertThat(getOperation(id).getResource()).isEmpty();
  }

  @Test
  void runsWithTheResourceThatAnInstallChangesAsSoonAsItsApplyBegins() throws TimeoutException {
    environment.getApply().complete(new ApplyResult());
    environment.setBeginning(replacement);

    String next = client
        .installUpdate(InstallUpdateRequest.newBuilder().setEnvironment("production").setName("weather").setVersion("1.3.0")
            .build())
        .await(TIMEOUT).getId();

    assertThat(getOperation(next)).isEqualTo(Operation.newBuilder()
        .setId(next)
        .setState(OperationState.OPERATION_STATE_RUNNING)
        .setResource("workloads.weather")
        .build());
  }

  @Test
  void runsWithTheResourceThatARollbackChangesAsSoonAsItsApplyBegins() throws TimeoutException {
    environment.getApply().complete(new ApplyResult());
    environment.setBeginning(replacement);

    String next = client
        .rollbackUpdate(RollbackUpdateRequest.newBuilder().setEnvironment("production").setName("weather").build())
        .await(TIMEOUT)
        .getId();

    assertThat(getOperation(next)).isEqualTo(Operation.newBuilder()
        .setId(next)
        .setState(OperationState.OPERATION_STATE_RUNNING)
        .setResource("workloads.weather")
        .build());
  }

  @Test
  void runsARollbackUntilItsApplyEnds() throws TimeoutException {
    environment.getApply().complete(new ApplyResult());

    String next = client
        .rollbackUpdate(RollbackUpdateRequest.newBuilder().setEnvironment("production").setName("weather").build())
        .await(TIMEOUT)
        .getId();

    assertThat(getOperation(next).getState()).isEqualTo(OperationState.OPERATION_STATE_RUNNING);
    environment.getApply().complete(new ApplyResult());
    assertThat(getOperation(next).getState()).isEqualTo(OperationState.OPERATION_STATE_SUCCEEDED);
  }

  @Test
  void givesTheOperationOverHttpJson() throws TimeoutException {
    progress.handle(new Progress.ChangeStarted(replacement));

    JsonResponse response = json.get("/v1/environments/production/operations/" + id);

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.toJson()).isEqualTo(new JsonObject().put("id", id)
        .put("state", "OPERATION_STATE_RUNNING")
        .put("resource", "workloads.weather"));
  }

  @Test
  void failsWithNotFoundForAnOperationItDidNotStart() throws TimeoutException {
    JsonResponse response = json.get("/v1/environments/production/operations/unknown");

    assertThatThrownBy(() -> getOperation("unknown")).isInstanceOfSatisfying(InvalidStatusException.class,
        failure -> assertThat(failure.actualStatus()).isEqualTo(GrpcStatus.NOT_FOUND));
    assertThat(response.statusCode()).isEqualTo(404);
    assertThat(response.body()).contains("The service started no operation 'unknown' in production.");
  }
}
