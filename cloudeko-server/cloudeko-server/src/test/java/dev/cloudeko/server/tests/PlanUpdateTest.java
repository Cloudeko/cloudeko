package dev.cloudeko.server.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.params.provider.Arguments.argumentSet;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.server.OrchestratorServer;
import dev.cloudeko.server.api.v1.OrchestratorServiceGrpcClient;
import dev.cloudeko.server.api.v1.PlanUpdateRequest;
import dev.cloudeko.server.api.v1.ResourceChange;
import dev.cloudeko.server.tests.JsonClient.JsonResponse;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.VertxException;
import io.vertx.core.json.JsonObject;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.GrpcClient;
import io.vertx.grpc.client.InvalidStatusException;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.junit5.VertxExtension;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@ExtendWith(VertxExtension.class)
class PlanUpdateTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final TestEnvironment environment = new TestEnvironment("production");
  private OrchestratorServiceGrpcClient client;
  private JsonClient json;

  @BeforeEach
  void deploy(Vertx vertx, @TempDir Path folder) throws TimeoutException {
    Path socket = folder.resolve("cloudeko.sock");
    vertx.deployVerticle(OrchestratorServer.create(new TestApplication(environment), socket.toString())).await(TIMEOUT);
    client = OrchestratorServiceGrpcClient.create(GrpcClient.client(vertx), SocketAddress.domainSocketAddress(socket
        .toString()));
    json = new JsonClient(vertx, socket);
  }

  private List<ResourceChange> planUpdate(String name, String version) throws TimeoutException {
    return client
        .planUpdate(PlanUpdateRequest.newBuilder().setEnvironment("production").setName(name).setVersion(version).build())
        .await(TIMEOUT)
        .getChangesList();
  }

  static Stream<Arguments> failures() {
    IllegalArgumentException missing = new IllegalArgumentException("The feed lists no version 9.9.9 of weather.");
    IllegalStateException noState = new IllegalStateException("The state keeps no version of weather.");
    Location location = new Location("cloudeko.yaml", 3, 5);
    ProjectException project = new ProjectException(location, "The project has no updates.");
    VertxException unreadable = new VertxException("The feed cannot be read.");
    return Stream.of(argumentSet("a missing package or version", missing, GrpcStatus.NOT_FOUND, 404), argumentSet(
        "a missing state", noState, GrpcStatus.FAILED_PRECONDITION, 400),
        argumentSet("a project error", project,
            GrpcStatus.FAILED_PRECONDITION, 400),
        argumentSet("any other failure", unreadable, GrpcStatus.UNAVAILABLE,
            503));
  }

  @Test
  void givesTheChangesOfThePlan() throws TimeoutException {
    dev.cloudeko.plan.ResourceChange update = new dev.cloudeko.plan.ResourceChange().setAction(ChangeAction.UPDATE)
        .setAddress(new ResourceAddress("artifacts", "weather"))
        .setReasons(List.of("url"));
    dev.cloudeko.plan.ResourceChange restart = new dev.cloudeko.plan.ResourceChange().setAction(ChangeAction.RESTART)
        .setAddress(new ResourceAddress("workloads", "frontend"))
        .setReasons(List.of("workloads.weather"));
    environment.setPlan(Future.succeededFuture(new Plan().setChanges(List.of(update, restart))));

    List<ResourceChange> changes = planUpdate("weather", "1.2.0");

    assertThat(changes).extracting(ResourceChange::getAction, ResourceChange::getAddress, ResourceChange::getReasonsList)
        .containsExactly(tuple("update", "artifacts.weather", List.of("url")), tuple("restart", "workloads.frontend",
            List.of("workloads.weather")));
  }

  @Test
  void plansTheInstallOfTheVersionWithoutApplyingIt() throws TimeoutException {
    planUpdate("weather", "1.2.0");

    assertThat(environment.getCalls()).containsExactly("install weather 1.2.0", "update");
    assertThat(environment.getAppliedPlans()).isEmpty();
  }

  @Test
  void givesNoChangeWhenTheVersionIsInstalled() throws TimeoutException {
    assertThat(planUpdate("weather", "1.1.0")).isEmpty();
  }

  @Test
  void plansOverHttpJson() throws TimeoutException {
    dev.cloudeko.plan.ResourceChange replace = new dev.cloudeko.plan.ResourceChange().setAction(ChangeAction.REPLACE)
        .setAddress(new ResourceAddress("workloads", "weather"))
        .setReasons(List.of("command"));
    environment.setPlan(Future.succeededFuture(new Plan().setChanges(List.of(replace))));

    JsonResponse response = json.post("/v1/environments/production/updates/weather:plan",
        new JsonObject().put("version", "1.2.0"));

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.toJson()).isEqualTo(new JsonObject("""
        {"changes": [{"action": "replace", "address": "workloads.weather", "reasons": ["command"]}]}
        """));
    assertThat(environment.getCalls()).contains("install weather 1.2.0");
  }

  @Test
  void failsWithInvalidArgumentWithoutAName() {
    assertThatThrownBy(() -> planUpdate("", "1.2.0")).isInstanceOfSatisfying(InvalidStatusException.class,
        failure -> assertThat(failure.actualStatus()).isEqualTo(GrpcStatus.INVALID_ARGUMENT));
    assertThat(environment.getCalls()).isEmpty();
  }

  @Test
  void failsWithInvalidArgumentWithoutAVersion() throws TimeoutException {
    JsonResponse response = json.post("/v1/environments/production/updates/weather:plan", new JsonObject());

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("Field 'version' must not be empty.");
    assertThat(environment.getCalls()).isEmpty();
  }

  @ParameterizedTest
  @MethodSource("failures")
  void failsWithTheStatusOfTheFailure(RuntimeException failure, GrpcStatus status, int statusCode)
      throws TimeoutException {
    environment.setPlan(Future.failedFuture(failure));

    JsonResponse response = json.post("/v1/environments/production/updates/weather:plan",
        new JsonObject().put("version", "9.9.9"));

    assertThatThrownBy(() -> planUpdate("weather", "9.9.9")).isInstanceOfSatisfying(InvalidStatusException.class,
        invalid -> assertThat(invalid.actualStatus()).isEqualTo(status));
    assertThat(response.statusCode()).isEqualTo(statusCode);
    assertThat(response.body()).contains(failure.getMessage());
  }
}
