package dev.cloudeko.server.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import dev.cloudeko.server.OrchestratorServer;
import dev.cloudeko.server.api.v1.ListUpdatesRequest;
import dev.cloudeko.server.api.v1.OrchestratorServiceGrpcClient;
import dev.cloudeko.server.api.v1.Package;
import dev.cloudeko.server.api.v1.PackageVersion;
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
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class ListUpdatesTest {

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

  private dev.cloudeko.update.PackageVersion createVersion(String version, String notes) {
    return new dev.cloudeko.update.PackageVersion().setVersion(version).setNotes(notes).setDigests(Map.of("linux-x64",
        "sha256:" + version));
  }

  private void publish(String installed) {
    environment.setUpdates(Future.succeededFuture(List.of(new dev.cloudeko.update.Package().setName("weather")
        .setInstalled(installed)
        .setVersions(List.of(createVersion("1.3.0", "Daily forecasts"), createVersion("1.2.0", "Hourly forecasts"),
            createVersion("1.1.0", null))))));
  }

  private List<Package> listUpdates() throws TimeoutException {
    return client.listUpdates(ListUpdatesRequest.newBuilder().setEnvironment("production").build()).await(TIMEOUT)
        .getPackagesList();
  }

  @Test
  void listsOnlyTheVersionsNewerThanTheInstalledOne() throws TimeoutException {
    publish("1.2.0");

    List<Package> packages = listUpdates();

    assertThat(packages).singleElement().satisfies(weather -> {
      assertThat(weather.getName()).isEqualTo("weather");
      assertThat(weather.getInstalledVersion()).isEqualTo("1.2.0");
      assertThat(weather.getVersionsList()).extracting(PackageVersion::getVersion).containsExactly("1.3.0");
    });
  }

  @Test
  void listsEveryVersionWhenNoneIsInstalled() throws TimeoutException {
    publish(null);

    List<Package> packages = listUpdates();

    assertThat(packages.getFirst().getInstalledVersion()).isEmpty();
    assertThat(packages.getFirst().getVersionsList()).extracting(PackageVersion::getVersion).containsExactly("1.3.0",
        "1.2.0", "1.1.0");
  }

  @Test
  void listsEveryVersionWhenTheFeedNoLongerListsTheInstalledOne() throws TimeoutException {
    publish("1.0.0");

    List<Package> packages = listUpdates();

    assertThat(packages.getFirst().getInstalledVersion()).isEqualTo("1.0.0");
    assertThat(packages.getFirst().getVersionsList()).extracting(PackageVersion::getVersion).containsExactly("1.3.0",
        "1.2.0", "1.1.0");
  }

  @Test
  void listsNoVersionWhenTheNewestIsInstalled() throws TimeoutException {
    publish("1.3.0");

    assertThat(listUpdates().getFirst().getVersionsList()).isEmpty();
  }

  @Test
  void givesTheNotesAndTheDigestsOfEachVersion() throws TimeoutException {
    publish(null);

    List<PackageVersion> versions = listUpdates().getFirst().getVersionsList();

    assertThat(versions.getFirst().getNotes()).isEqualTo("Daily forecasts");
    assertThat(versions.getFirst().getDigestsMap()).containsExactly(entry("linux-x64", "sha256:1.3.0"));
    assertThat(versions.getLast().getNotes()).isEmpty();
  }

  @Test
  void listsNoPackageWhenTheFeedHasNone() throws TimeoutException {
    assertThat(listUpdates()).isEmpty();
  }

  @Test
  void listsOverHttpJson() throws TimeoutException {
    publish("1.1.0");

    JsonResponse response = json.get("/v1/environments/production/updates");

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.toJson()).isEqualTo(new JsonObject("""
        {"packages": [{"name": "weather", "installedVersion": "1.1.0", "versions": [
          {"version": "1.3.0", "notes": "Daily forecasts", "digests": {"linux-x64": "sha256:1.3.0"}},
          {"version": "1.2.0", "notes": "Hourly forecasts", "digests": {"linux-x64": "sha256:1.2.0"}}
        ]}]}
        """));
  }

  @Test
  void failsWithFailedPreconditionWhenTheProjectHasNoUpdates() throws TimeoutException {
    environment.setUpdates(Future.failedFuture(new IllegalStateException("The project has no updates.")));

    assertThatThrownBy(this::listUpdates).isInstanceOfSatisfying(InvalidStatusException.class,
        failure -> assertThat(failure.actualStatus()).isEqualTo(GrpcStatus.FAILED_PRECONDITION));
    assertThat(json.get("/v1/environments/production/updates").body()).contains("The project has no updates.");
  }

  @Test
  void failsWithUnavailableWhenTheFeedCannotBeRead() {
    environment.setUpdates(Future.failedFuture(new SecurityException("The signature of the feed does not match.")));

    assertThatThrownBy(this::listUpdates).isInstanceOfSatisfying(InvalidStatusException.class,
        failure -> assertThat(failure.actualStatus()).isEqualTo(GrpcStatus.UNAVAILABLE));
  }
}
