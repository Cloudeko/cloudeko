package dev.cloudeko.server.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.cloudeko.plan.Plan;
import dev.cloudeko.server.OrchestratorServer;
import dev.cloudeko.server.api.v1.Operation;
import dev.cloudeko.server.api.v1.OperationState;
import dev.cloudeko.server.api.v1.OrchestratorServiceGrpcClient;
import dev.cloudeko.server.api.v1.RollbackUpdateRequest;
import dev.cloudeko.server.tests.JsonClient.JsonResponse;
import io.vertx.core.Future;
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
class RollbackUpdateTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final TestEnvironment environment = new TestEnvironment("production");
  private final Plan plan = new Plan().setEnvironment("production").setSerial(8);
  private OrchestratorServiceGrpcClient client;
  private JsonClient json;

  @BeforeEach
  void deploy(Vertx vertx, @TempDir Path folder) throws TimeoutException {
    Path socket = folder.resolve("cloudeko.sock");
    vertx.deployVerticle(OrchestratorServer.create(new TestApplication(environment), socket.toString())).await(TIMEOUT);
    client = OrchestratorServiceGrpcClient.create(GrpcClient.client(vertx), SocketAddress.domainSocketAddress(socket
        .toString()));
    json = new JsonClient(vertx, socket);
    environment.setPlan(Future.succeededFuture(plan));
  }

  private Operation rollbackUpdate(String name) throws TimeoutException {
    return client.rollbackUpdate(RollbackUpdateRequest.newBuilder().setEnvironment("production").setName(name).build())
        .await(TIMEOUT);
  }

  @Test
  void startsARunningOperationThatAppliesThePlanOfThePreviousVersion() throws TimeoutException {
    Operation operation = rollbackUpdate("weather");

    assertThat(operation.getId()).isNotEmpty();
    assertThat(operation.getState()).isEqualTo(OperationState.OPERATION_STATE_RUNNING);
    assertThat(environment.getCalls()).containsExactly("rollback weather", "update", "apply");
    assertThat(environment.getAppliedPlans()).singleElement().isSameAs(plan);
  }

  @Test
  void rollsBackOverHttpJson() throws TimeoutException {
    JsonResponse response = json.post("/v1/environments/production/updates/weather:rollback", new JsonObject());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.toJson().getString("state")).isEqualTo("OPERATION_STATE_RUNNING");
    assertThat(environment.getCalls()).containsExactly("rollback weather", "update", "apply");
  }

  @Test
  void failsWithInvalidArgumentWithoutAName() {
    assertThatThrownBy(() -> rollbackUpdate("")).isInstanceOfSatisfying(InvalidStatusException.class,
        failure -> assertThat(failure.actualStatus()).isEqualTo(GrpcStatus.INVALID_ARGUMENT));
    assertThat(environment.getCalls()).isEmpty();
  }

  @Test
  void failsWithFailedPreconditionWhenTheStateKeepsNoPreviousVersion() throws TimeoutException {
    environment.setPlan(Future.failedFuture(new IllegalStateException(
        "The state keeps no version of weather before 1.1.0.")));

    JsonResponse response = json.post("/v1/environments/production/updates/weather:rollback", new JsonObject());

    assertThatThrownBy(() -> rollbackUpdate("weather")).isInstanceOfSatisfying(InvalidStatusException.class,
        failure -> assertThat(failure.actualStatus()).isEqualTo(GrpcStatus.FAILED_PRECONDITION));
    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("The state keeps no version of weather before 1.1.0.");
    assertThat(environment.getAppliedPlans()).isEmpty();
  }

  @Test
  void failsWithNotFoundForAPackageTheProjectDoesNotHave() {
    environment.setPlan(Future.failedFuture(new IllegalArgumentException("The project has no package forecast.")));

    assertThatThrownBy(() -> rollbackUpdate("forecast")).isInstanceOfSatisfying(InvalidStatusException.class,
        failure -> assertThat(failure.actualStatus()).isEqualTo(GrpcStatus.NOT_FOUND));
    assertThat(environment.getCalls()).containsExactly("rollback forecast", "update");
  }
}
