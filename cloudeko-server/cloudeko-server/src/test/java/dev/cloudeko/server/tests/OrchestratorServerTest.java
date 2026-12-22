package dev.cloudeko.server.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.cloudeko.plan.Plan;
import dev.cloudeko.server.OrchestratorServer;
import dev.cloudeko.server.api.v1.GetOperationRequest;
import dev.cloudeko.server.api.v1.InstallUpdateRequest;
import dev.cloudeko.server.api.v1.ListUpdatesRequest;
import dev.cloudeko.server.api.v1.OrchestratorServiceGrpcClient;
import dev.cloudeko.server.tests.JsonClient.JsonResponse;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.GrpcClient;
import io.vertx.grpc.client.InvalidStatusException;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.net.SocketException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class OrchestratorServerTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final TestEnvironment dev = new TestEnvironment("dev");
  private final TestEnvironment production = new TestEnvironment("production");
  private Vertx vertx;
  private Path folder;
  private Path socket;

  @BeforeEach
  void createSocket(Vertx vertx, @TempDir Path folder) {
    this.vertx = vertx;
    this.folder = folder;
    socket = folder.resolve("cloudeko.sock");
  }

  private String deploy(Path socket) throws TimeoutException {
    return vertx.deployVerticle(OrchestratorServer.create(new TestApplication(dev, production), socket.toString()))
        .await(TIMEOUT);
  }

  private OrchestratorServiceGrpcClient client() {
    return OrchestratorServiceGrpcClient.create(GrpcClient.client(vertx), SocketAddress.domainSocketAddress(socket
        .toString()));
  }

  private Future<?> listUpdates(String environment) {
    return client().listUpdates(ListUpdatesRequest.newBuilder().setEnvironment(environment).build());
  }

  @Test
  void servesOnTheSocket() throws TimeoutException {
    deploy(socket);

    listUpdates("dev").await(TIMEOUT);

    assertThat(dev.getCalls()).containsExactly("updates");
  }

  @Test
  void servesTheEnvironmentThatACallNames() throws TimeoutException {
    deploy(socket);

    listUpdates("production").await(TIMEOUT);

    assertThat(production.getCalls()).containsExactly("updates");
    assertThat(dev.getCalls()).isEmpty();
  }

  @Test
  void servesTheEnvironmentThatAnHttpPathNames() throws TimeoutException {
    deploy(socket);

    JsonResponse response = new JsonClient(vertx, socket).get("/v1/environments/dev/updates");

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(dev.getCalls()).containsExactly("updates");
    assertThat(production.getCalls()).isEmpty();
  }

  @Test
  void failsWithNotFoundOnAnUnknownEnvironment() throws TimeoutException {
    deploy(socket);

    assertThatThrownBy(() -> listUpdates("staging").await(TIMEOUT)).isInstanceOfSatisfying(
        InvalidStatusException.class, failure -> assertThat(failure.actualStatus()).isEqualTo(GrpcStatus.NOT_FOUND));
    assertThat(new JsonClient(vertx, socket).get("/v1/environments/staging/updates").body()).contains(
        "The project has no environment staging.");
  }

  @Test
  void failsWithInvalidArgumentWithoutAnEnvironment() throws TimeoutException {
    deploy(socket);

    assertThatThrownBy(() -> listUpdates("").await(TIMEOUT)).isInstanceOfSatisfying(InvalidStatusException.class,
        failure -> assertThat(failure.actualStatus()).isEqualTo(GrpcStatus.INVALID_ARGUMENT));
    assertThat(dev.getCalls()).isEmpty();
    assertThat(production.getCalls()).isEmpty();
  }

  @Test
  void keepsTheOperationsOfEachEnvironmentApart() throws TimeoutException {
    deploy(socket);
    production.setPlan(Future.succeededFuture(new Plan()));
    String id = client().installUpdate(InstallUpdateRequest.newBuilder().setEnvironment("production").setName(
        "weather").setVersion("1.2.0").build()).await(TIMEOUT).getId();

    assertThatThrownBy(() -> client().getOperation(GetOperationRequest.newBuilder().setEnvironment("dev").setId(id)
        .build()).await(TIMEOUT)).isInstanceOfSatisfying(InvalidStatusException.class, failure -> assertThat(failure
            .actualStatus()).isEqualTo(GrpcStatus.NOT_FOUND));
    assertThat(client().getOperation(GetOperationRequest.newBuilder().setEnvironment("production").setId(id).build())
        .await(TIMEOUT).getId()).isEqualTo(id);
  }

  @Test
  void addsOneProgressHandlerToEachEnvironment() throws TimeoutException {
    deploy(socket);

    assertThat(dev.getProgressHandlers()).hasSize(1);
    assertThat(production.getProgressHandlers()).hasSize(1);
  }

  @Test
  void replacesAStaleSocketFile() throws IOException, TimeoutException {
    Files.writeString(socket, "left by a process that crashed");

    deploy(socket);
    listUpdates("dev").await(TIMEOUT);

    assertThat(dev.getCalls()).containsExactly("updates");
  }

  @Test
  void failsToDeployWhenTheSocketCannotBeOpened() {
    Path missing = folder.resolve("missing/cloudeko.sock");

    assertThatThrownBy(() -> deploy(missing)).isInstanceOf(SocketException.class).hasMessageStartingWith("Socket '"
        + missing + "' cannot be opened: ");
    assertThat(dev.getCalls()).isEmpty();
  }

  @Test
  void failsToDeployOnASocketPathLongerThanTheLimit() {
    Path tooLong = folder.resolve("s".repeat(107 - folder.toString().length() - 1));

    assertThatThrownBy(() -> deploy(tooLong)).isInstanceOf(IllegalArgumentException.class).hasMessage(
        "The socket path " + tooLong + " is 107 bytes long, and a Unix domain socket path can be at most 106 bytes.");
    assertThat(tooLong).doesNotExist();
  }

  @Test
  void stopsServingOnceUndeployed() throws TimeoutException {
    String deployment = deploy(socket);

    vertx.undeploy(deployment).await(TIMEOUT);

    assertThatThrownBy(() -> listUpdates("dev").await(TIMEOUT)).isInstanceOf(SocketException.class);
    assertThat(socket).doesNotExist();
    assertThat(dev.getCalls()).isEmpty();
  }
}
