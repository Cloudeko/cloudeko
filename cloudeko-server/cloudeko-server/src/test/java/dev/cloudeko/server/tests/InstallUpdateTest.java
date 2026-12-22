package dev.cloudeko.server.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.cloudeko.plan.Plan;
import dev.cloudeko.server.OrchestratorServer;
import dev.cloudeko.server.api.v1.InstallUpdateRequest;
import dev.cloudeko.server.api.v1.Operation;
import dev.cloudeko.server.api.v1.OperationState;
import dev.cloudeko.server.api.v1.OrchestratorServiceGrpcClient;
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
class InstallUpdateTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final TestEnvironment environment = new TestEnvironment("production");
  private final Plan plan = new Plan().setEnvironment("production").setSerial(7);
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

  private Operation installUpdate(String name, String version) throws TimeoutException {
    return client
        .installUpdate(InstallUpdateRequest.newBuilder().setEnvironment("production").setName(name).setVersion(version).build())
        .await(
            TIMEOUT);
  }

  @Test
  void startsARunningOperationThatAppliesThePlanOfTheVersion() throws TimeoutException {
    Operation operation = installUpdate("weather", "1.2.0");

    assertThat(operation.getId()).isNotEmpty();
    assertThat(operation.getState()).isEqualTo(OperationState.OPERATION_STATE_RUNNING);
    assertThat(operation.getResource()).isEmpty();
    assertThat(operation.getError()).isEmpty();
    assertThat(environment.getCalls()).containsExactly("install weather 1.2.0", "update", "apply");
    assertThat(environment.getAppliedPlans()).singleElement().isSameAs(plan);
  }

  @Test
  void givesEachInstallAnOperationOfItsOwn() throws TimeoutException {
    Operation first = installUpdate("weather", "1.2.0");
    environment.getApply().fail("workloads.weather: exited with 1");

    Operation second = installUpdate("weather", "1.1.0");

    assertThat(second.getId()).isNotEqualTo(first.getId());
    assertThat(environment.getAppliedPlans()).hasSize(2);
  }

  @Test
  void installsOverHttpJson() throws TimeoutException {
    JsonResponse response = json.post("/v1/environments/production/updates/weather:install",
        new JsonObject().put("version", "1.2.0"));

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.toJson().getString("id")).isNotEmpty();
    assertThat(response.toJson().getString("state")).isEqualTo("OPERATION_STATE_RUNNING");
    assertThat(environment.getCalls()).containsExactly("install weather 1.2.0", "update", "apply");
  }

  @Test
  void failsWithInvalidArgumentWithoutAName() {
    assertThatThrownBy(() -> installUpdate("", "1.2.0")).isInstanceOfSatisfying(InvalidStatusException.class,
        failure -> assertThat(failure.actualStatus()).isEqualTo(GrpcStatus.INVALID_ARGUMENT));
    assertThat(environment.getCalls()).isEmpty();
  }

  @Test
  void failsWithInvalidArgumentWithoutAVersion() throws TimeoutException {
    JsonResponse response = json.post("/v1/environments/production/updates/weather:install", new JsonObject());

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("Field 'version' must not be empty.");
    assertThat(environment.getAppliedPlans()).isEmpty();
  }

  @Test
  void failsWithNotFoundAndAppliesNothingWhenTheFeedListsNoSuchVersion() throws TimeoutException {
    environment.setPlan(Future.failedFuture(new IllegalArgumentException(
        "The feed lists no version 9.9.9 of weather for linux-x64.")));

    JsonResponse response = json.post("/v1/environments/production/updates/weather:install",
        new JsonObject().put("version", "9.9.9"));

    assertThatThrownBy(() -> installUpdate("weather", "9.9.9")).isInstanceOfSatisfying(InvalidStatusException.class,
        failure -> assertThat(failure.actualStatus()).isEqualTo(GrpcStatus.NOT_FOUND));
    assertThat(response.statusCode()).isEqualTo(404);
    assertThat(response.body()).contains("The feed lists no version 9.9.9 of weather for linux-x64.");
    assertThat(environment.getAppliedPlans()).isEmpty();
  }
}
