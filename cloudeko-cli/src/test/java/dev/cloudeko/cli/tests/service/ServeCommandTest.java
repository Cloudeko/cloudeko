package dev.cloudeko.cli.tests.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.cloudeko.cli.tests.Console;
import dev.cloudeko.cli.tests.ConsoleExtension;
import dev.cloudeko.cli.tests.TestFeedServer;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.supervisor.api.v1.ListProcessesRequest;
import dev.cloudeko.supervisor.api.v1.Process;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpClientRequest;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.RequestOptions;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.core.net.SocketAddress;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class ServeCommandTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  @BeforeEach
  void startFeed(Vertx vertx, ProjectFolder project) throws GeneralSecurityException, TimeoutException {
    new TestFeedServer(vertx).start().addVersion("2", "Hourly forecasts", TestFeedServer.TARGET).addVersion("1", null,
        TestFeedServer.TARGET).writeProject(project);
  }

  @BeforeEach
  void createRuntimeFolder(ProjectFolder project) throws IOException {
    Files.createDirectories(project.getRuntimeFolder());
  }

  private Future<JsonObject> getUpdates(Vertx vertx, Path socket) {
    return get(vertx, socket, "/v1/environments/dev/updates").map(response -> new JsonObject(response.getString(
        "body")));
  }

  private Future<JsonObject> get(Vertx vertx, Path socket, String path) {
    return vertx.createHttpClient()
        .request(new RequestOptions().setServer(SocketAddress.domainSocketAddress(socket.toString())).setMethod(
            HttpMethod.GET).setHost("localhost").setURI(path).putHeader("content-type", "application/json"))
        .compose(HttpClientRequest::send)
        .compose(response -> response.body().map(body -> new JsonObject().put("status", response.statusCode()).put(
            "body", body.toString())));
  }

  private List<String> serveVersions(Vertx vertx, Console console, ProjectFolder project, ServiceDeployment services)
      throws IOException, InterruptedException, ExecutionException, TimeoutException {
    Path socket = project.getRuntimeFolder().resolve("cloudeko.sock");
    Files.createDirectories(project.getRuntimeFolder());
    FutureTask<Integer> serve = new FutureTask<>(() -> console.cloudeko(project, services, "serve", "--foreground"));
    Thread thread = Thread.ofPlatform().daemon().start(serve);
    console.awaitOutput("The orchestrator of every environment serves on " + socket + ".", TIMEOUT);
    JsonObject updates = getUpdates(vertx, socket).await(TIMEOUT);
    thread.interrupt();
    serve.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
    return updates.getJsonArray("packages").stream().map(JsonObject.class::cast).flatMap(listed -> listed
        .getJsonArray("versions", new JsonArray()).stream().map(version -> listed.getString("name") + " "
            + ((JsonObject) version).getString("version")))
        .toList();
  }

  private List<String> listVersions(Console console, ProjectFolder project, ServiceDeployment services) {
    console.succeed(project, services, "update", "list", "--env", "dev");
    return console.output().lines().skip(1).map(line -> line.split(" {2,}")).map(cells -> cells[0] + " " + cells[1]
        .substring(cells[1].lastIndexOf(' ') + 1)).toList();
  }

  @Test
  void servesTheVersionsThatUpdateListPrintsWhenNoneIsInstalled(Vertx vertx, Console console, ProjectFolder project,
      ServiceDeployment services) throws IOException, InterruptedException, ExecutionException, TimeoutException {
    List<String> printed = listVersions(console, project, services);

    List<String> served = serveVersions(vertx, console, project, services);

    assertThat(printed).containsExactly("app 2", "app 1");
    assertThat(served).isEqualTo(printed);
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      1 | app 2
      2 |
      """)
  void servesTheVersionsThatUpdateListPrintsOnceOneIsInstalled(String installed, String newer, Vertx vertx,
      Console console, ProjectFolder project, ServiceDeployment services) throws IOException, InterruptedException,
      ExecutionException, TimeoutException {
    console.succeed(project, services, "update", "install", "app", installed, "--env", "dev");
    List<String> printed = listVersions(console, project, services);

    List<String> served = serveVersions(vertx, console, project, services);

    assertThat(printed).isEqualTo(newer == null ? List.of() : List.of(newer));
    assertThat(served).isEqualTo(printed);
  }

  @Test
  void servesTheUpdatesOfTheEnvironmentOnItsSocketUntilItIsStopped(Vertx vertx, Console console,
      ProjectFolder project, ServiceDeployment services) throws IOException, InterruptedException,
      ExecutionException, TimeoutException {
    Path socket = project.getRuntimeFolder().resolve("cloudeko.sock");
    Files.createDirectories(project.getRuntimeFolder());
    FutureTask<Integer> serve = new FutureTask<>(() -> console.cloudeko(project, services, "serve", "--foreground"));
    Thread thread = Thread.ofPlatform().daemon().start(serve);
    console.awaitOutput("The orchestrator of every environment serves on " + socket + ".", TIMEOUT);

    JsonObject updates = getUpdates(vertx, socket).await(TIMEOUT);
    thread.interrupt();
    serve.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);

    assertThat(updates.getJsonArray("packages")).hasSize(1);
    JsonObject listed = updates.getJsonArray("packages").getJsonObject(0);
    assertThat(listed.getString("name")).isEqualTo("app");
    assertThat(listed.getJsonArray("versions").stream().map(version -> ((JsonObject) version).getString("version")))
        .containsExactly("2", "1");
    assertThatThrownBy(() -> getUpdates(vertx, socket).await(TIMEOUT)).isNotInstanceOf(TimeoutException.class);
  }

  @Test
  void startsItselfUnderTheSupervisorAndFailsWhenItNeverAnswers(Console console, ProjectFolder project,
      ServiceDeployment services, @TempDir Path distribution) throws IOException, TimeoutException {
    Path arguments = distribution.resolve("arguments.txt");
    Files.createDirectories(distribution.resolve("bin"));
    Files.writeString(distribution.resolve("bin/cloudeko"), "#!/bin/sh\necho \"$@\" > " + arguments
        + "\nexec sleep 60\n");
    Files.setPosixFilePermissions(distribution.resolve("bin/cloudeko"), PosixFilePermissions.fromString(
        "rwxr-xr-x"));

    int exitCode = console.cloudeko(project, services, "serve", "--distribution", distribution.toString());

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo(project.getRuntimeFolder().resolve("cloudeko.sock") + " did not respond within "
        + "30 s. Its output is in supervisor.log in the data folder.\n");
    assertThat(arguments).hasContent("--project " + project.getFolder() + " --data " + project.getDataFolder()
        + " --runtime " + project.getRuntimeFolder() + " --supervisor-socket " + services.getSupervisorSocket()
        + " --artifacts-socket " + services
            .getArtifactsSocket()
        + " --kms-socket " + services.getKmsSocket() + " --distribution " + distribution
        + " serve --foreground");
    assertThat(services.getSupervisor().listProcesses(ListProcessesRequest.getDefaultInstance()).await(TIMEOUT)
        .getProcessesList()).extracting(Process::getId).contains("cloudeko-serve");
  }

  @Test
  void failsWithoutTheDistributionWhenTheSupervisorRunsIt(Console console, ProjectFolder project,
      ServiceDeployment services) throws TimeoutException {
    int exitCode = console.cloudeko(project, services, "serve");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The command line has no --distribution, the folder of the binary that the "
        + "supervisor runs. The launcher sets it.\n");
    assertThat(services.getSupervisor().listProcesses(ListProcessesRequest.getDefaultInstance()).await(TIMEOUT)
        .getProcessesList()).extracting(Process::getId).doesNotContain("cloudeko-serve");
  }

  @Test
  void servesEveryEnvironmentOnOneSocket(Vertx vertx, Console console, ProjectFolder project,
      ServiceDeployment services) throws IOException, InterruptedException, ExecutionException, TimeoutException {
    project.edit("cloudeko.yaml", "  dev: {mode: live, values: dev.vars.yaml}\n", "  dev: {mode: live, values: "
        + "dev.vars.yaml}\n  staging: {mode: live, values: dev.vars.yaml}\n");
    console.succeed(project, services, "update", "install", "app", "1", "--env", "staging");
    Path socket = project.getRuntimeFolder().resolve("cloudeko.sock");
    Files.createDirectories(project.getRuntimeFolder());
    FutureTask<Integer> serve = new FutureTask<>(() -> console.cloudeko(project, services, "serve", "--foreground"));
    Thread thread = Thread.ofPlatform().daemon().start(serve);
    console.awaitOutput("The orchestrator of every environment serves on " + socket + ".", TIMEOUT);

    JsonObject dev = get(vertx, socket, "/v1/environments/dev/updates").await(TIMEOUT);
    JsonObject staging = get(vertx, socket, "/v1/environments/staging/updates").await(TIMEOUT);
    thread.interrupt();
    serve.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);

    assertThat(new JsonObject(dev.getString("body")).getJsonArray("packages").getJsonObject(0).getString(
        "installedVersion", "")).isEmpty();
    assertThat(new JsonObject(staging.getString("body")).getJsonArray("packages").getJsonObject(0).getString(
        "installedVersion")).isEqualTo("1");
  }

  @Test
  void answersNotFoundForAnEnvironmentItDoesNotHave(Vertx vertx, Console console, ProjectFolder project,
      ServiceDeployment services) throws IOException, InterruptedException, ExecutionException, TimeoutException {
    Path socket = project.getRuntimeFolder().resolve("cloudeko.sock");
    Files.createDirectories(project.getRuntimeFolder());
    FutureTask<Integer> serve = new FutureTask<>(() -> console.cloudeko(project, services, "serve", "--foreground"));
    Thread thread = Thread.ofPlatform().daemon().start(serve);
    console.awaitOutput("The orchestrator of every environment serves on " + socket + ".", TIMEOUT);

    JsonObject response = get(vertx, socket, "/v1/environments/production/updates").await(TIMEOUT);
    thread.interrupt();
    serve.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);

    assertThat(response.getInteger("status")).isEqualTo(404);
    assertThat(response.getString("body")).contains("The project has no environment production.");
  }

  @Test
  void servesWithADataFolderWhosePathIsTooLongForASocket(Vertx vertx, Console console, ProjectFolder project,
      ServiceDeployment services, @TempDir Path folder) throws IOException, InterruptedException, ExecutionException,
      TimeoutException {
    Path data = folder.resolve("d".repeat(120));
    Path socket = project.getRuntimeFolder().resolve("cloudeko.sock");
    Files.createDirectories(project.getRuntimeFolder());
    FutureTask<Integer> serve = new FutureTask<>(() -> console.cloudeko(console.options(project, services)
        .setDataFolder(data.toString()), "serve", "--foreground"));
    Thread thread = Thread.ofPlatform().daemon().start(serve);
    console.awaitOutput("The orchestrator of every environment serves on " + socket + ".", TIMEOUT);

    JsonObject updates = getUpdates(vertx, socket).await(TIMEOUT);
    thread.interrupt();
    serve.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);

    assertThat((data + "/cloudeko.sock").length()).isGreaterThan(106);
    assertThat(updates.getJsonArray("packages")).hasSize(1);
    assertThat(data.resolve("cloudeko.sock")).doesNotExist();
  }

  @Test
  void failsOnARuntimeFolderWhoseSocketPathIsLongerThanTheLimit(Console console, ProjectFolder project,
      ServiceDeployment services, @TempDir Path folder) {
    Path runtime = folder.resolve("r".repeat(107 - folder.toString().length() - "//cloudeko.sock".length()));
    String socket = runtime + "/cloudeko.sock";

    int exitCode = console.cloudeko(console.options(project, services).setRuntimeFolder(runtime.toString()), "serve",
        "--foreground");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The socket path " + socket + " is 107 bytes long, and a Unix domain "
        + "socket path can be at most 106 bytes.\n");
    assertThat(Path.of(socket)).doesNotExist();
  }
}
