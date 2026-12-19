package dev.cloudeko.engine.tests.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.google.protobuf.Duration;
import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.provider.impl.WorkloadsProvider;
import dev.cloudeko.engine.provider.internal.PlannedChange;
import dev.cloudeko.supervisor.api.v1.ListProcessesRequest;
import dev.cloudeko.supervisor.api.v1.Process;
import dev.cloudeko.supervisor.api.v1.ProcessState;
import dev.cloudeko.supervisor.api.v1.RemoveProcessRequest;
import dev.cloudeko.supervisor.api.v1.StopProcessRequest;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WorkloadsProviderTest extends ServiceTest {

  private static final String SERVER = """
      import com.sun.net.httpserver.HttpServer;
      import java.net.InetSocketAddress;

      public class Server {
        public static void main(String[] arguments) throws Exception {
          HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1",
              Integer.parseInt(System.getenv("PORT"))), 0);
          server.createContext("/", exchange -> {
            byte[] body = System.getenv().getOrDefault("GREETING", "hello").getBytes();
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
          });
          server.start();
          System.out.println("listening");
        }
      }
      """;

  private static final String SOCKET = """
      import java.net.StandardProtocolFamily;
      import java.net.UnixDomainSocketAddress;
      import java.nio.channels.ServerSocketChannel;

      public class Socket {
        public static void main(String[] arguments) throws Exception {
          ServerSocketChannel channel = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
          channel.bind(UnixDomainSocketAddress.of(arguments[0]));
          while (true) {
            channel.accept().close();
          }
        }
      }
      """;

  private WorkloadsProvider provider;

  @BeforeEach
  void createProvider() throws IOException {
    provider = new WorkloadsProvider(vertx, supervisor, project.toString(), data.toString(), "weather", "dev");
    Files.writeString(project.resolve("Server.java"), SERVER);
    Files.writeString(project.resolve("Socket.java"), SOCKET);
  }

  private JsonObject server() {
    return new JsonObject().put("run", "always").put("command", new JsonArray().add(JAVA).add(project.resolve(
        "Server.java").toString())).put("ports", new JsonArray().add("http")).put("ready", new JsonObject().put("http",
            "/ready").put("port", "http"));
  }

  private JsonObject shell(String script) {
    return new JsonObject().put("run", "once").put("command", new JsonArray().add("/bin/sh").add("-c").add(script));
  }

  private List<Process> processes() throws TimeoutException {
    return supervisor.listProcesses(ListProcessesRequest.getDefaultInstance()).await(TIMEOUT).getProcessesList();
  }

  private String get(int port) throws TimeoutException {
    return vertx.createHttpClient().request(HttpMethod.GET, port, "127.0.0.1", "/").compose(request -> request.send())
        .compose(response -> response.body()).await(TIMEOUT).toString();
  }

  @Test
  void plansTheDataFolderOfANewWorkloadAndNoPortYet() throws TimeoutException {
    PlannedChange change = provider.plan("workloads.web", null, server(), Set.of()).await(TIMEOUT);

    assertThat(change.action()).isEqualTo(ChangeAction.CREATE);
    assertThat(change.attributes()).isEqualTo(new JsonObject().put("data", data + "/workloads/web"));
  }

  @Test
  void plansAFixedPortBeforeTheApply() throws TimeoutException {
    JsonObject keys = server().put("ports", new JsonArray().add(new JsonObject().put("name", "web").put("port",
        8080)));

    PlannedChange change = provider.plan("workloads.web", null, keys, Set.of()).await(TIMEOUT);

    assertThat(change.attributes().getJsonObject("ports")).isEqualTo(new JsonObject().put("web", 8080));
    assertThat(change.attributes().getString("url")).isEqualTo("http://127.0.0.1:8080");
  }

  @Test
  void plansAReplacementThatKeepsThePortsOnAnyChange() throws TimeoutException {
    JsonObject prior = new JsonObject().put("data", data + "/workloads/web").put("ports", new JsonObject().put("http",
        41000)).put("url", "http://127.0.0.1:41000").put("pid", 7).put("stop", "10s");

    PlannedChange changed = provider.plan("workloads.web", prior, server(), Set.of("env")).await(TIMEOUT);
    PlannedChange unchanged = provider.plan("workloads.web", prior, server(), Set.of()).await(TIMEOUT);

    assertThat(changed.action()).isEqualTo(ChangeAction.REPLACE);
    assertThat(changed.attributes().getString("url")).isEqualTo("http://127.0.0.1:41000");
    assertThat(unchanged.action()).isNull();
    assertThat(unchanged.attributes()).isEqualTo(prior);
  }

  @Test
  void runsAWorkloadUntilItIsReadyOverHttp() throws TimeoutException {
    JsonObject attributes = provider.apply("workloads.web", null, server().put("env", new JsonObject().put("GREETING",
        "hi"))).await(TIMEOUT);

    int port = attributes.getJsonObject("ports").getInteger("http");
    assertThat(attributes.getString("url")).isEqualTo("http://127.0.0.1:" + port);
    assertThat(attributes.getLong("pid")).isPositive();
    assertThat(attributes.getString("stop")).isEqualTo("10s");
    assertThat(get(port)).isEqualTo("hi");
    assertThat(processes()).singleElement().satisfies(process -> assertThat(process.getId()).isEqualTo(
        "weather/web"));
  }

  @Test
  void checksTheFirstPortWithoutAReadyKey() throws TimeoutException {
    JsonObject attributes = provider.apply("workloads.web", null, server().put("ready", (Object) null)).await(TIMEOUT);

    assertThat(get(attributes.getJsonObject("ports").getInteger("http"))).isEqualTo("hello");
  }

  @Test
  void checksATcpPort() throws TimeoutException {
    JsonObject attributes = provider.apply("workloads.web", null, server().put("ready", new JsonObject().put("tcp",
        "http"))).await(TIMEOUT);

    assertThat(get(attributes.getJsonObject("ports").getInteger("http"))).isEqualTo("hello");
  }

  @Test
  void checksAUnixSocketInItsWorkingFolder() throws TimeoutException {
    JsonObject keys = new JsonObject().put("run", "always").put("command", new JsonArray().add(JAVA).add(project
        .resolve("Socket.java").toString()).add("web.sock")).put("ready", new JsonObject().put("socket", "web.sock"));

    JsonObject attributes = provider.apply("workloads.web", null, keys).await(TIMEOUT);

    assertThat(data.resolve("workloads/web/web.sock")).exists();
    assertThat(attributes.containsKey("ports")).isFalse();
  }

  private Process process(String id) throws TimeoutException {
    return processes().stream().filter(process -> process.getId().equals(id)).findFirst().orElseThrow();
  }

  private Process awaitRestarts(String id, int restarts) throws TimeoutException {
    Process process = process(id);
    while (process.getRestarts() < restarts || process.getState() != ProcessState.PROCESS_STATE_RUNNING) {
      vertx.timer(100).await(TIMEOUT);
      process = process(id);
    }
    return process;
  }

  @Test
  void failsWhenAWorkloadExitsBeforeItIsReadyAndEndsItsRestarts() throws TimeoutException {
    JsonObject keys = server().put("command", new JsonArray().add("/bin/sh").add("-c").add("exit 4"));

    assertThat(catchThrowable(() -> provider.apply("workloads.web", null, keys).await(TIMEOUT))).isInstanceOf(
        IllegalStateException.class).hasMessage("workloads.web exited with code 4 before it was ready.");
    vertx.timer(1500).await(TIMEOUT);
    assertThat(process("weather/web").getRestarts()).isZero();
    assertThat(process("weather/web").getState()).isEqualTo(ProcessState.PROCESS_STATE_EXITED);
  }

  @Test
  void failsWhenAWorkloadStartsAgainBeforeItIsReady() throws TimeoutException {
    JsonObject keys = server().put("command", new JsonArray().add("/bin/sh").add("-c").add("sleep 0.2; exit 0"))
        .put("ready", new JsonObject().put("http", "/never").put("port", "http"));

    assertThat(catchThrowable(() -> provider.apply("workloads.web", null, keys).await(TIMEOUT))).isInstanceOf(
        IllegalStateException.class).hasMessageMatching(
            "workloads\\.web (exited with code 0|exited and started "
                + "again) before it was ready\\.");
    vertx.timer(1500).await(TIMEOUT);
    assertThat(process("weather/web").getState()).isEqualTo(ProcessState.PROCESS_STATE_EXITED);
  }

  @Test
  void hasAnAlwaysStartedAgainByTheSupervisorWhenItExits() throws TimeoutException {
    JsonObject prior = provider.apply("workloads.web", null, server()).await(TIMEOUT);
    ProcessHandle.of(prior.getLong("pid")).orElseThrow().destroyForcibly();

    Process restarted = awaitRestarts("weather/web", 1);

    assertThat(restarted.getPid()).isNotEqualTo(prior.getLong("pid"));
    assertThat(provider.read("workloads.web", prior).await(TIMEOUT)).isEqualTo(prior.copy().put("pid", restarted
        .getPid()));
    String body = null;
    while (body == null) {
      try {
        body = get(prior.getJsonObject("ports").getInteger("http"));
      } catch (Exception failure) {
        vertx.timer(100).await(TIMEOUT);
      }
    }
    assertThat(body).isEqualTo("hello");
  }

  @Test
  void neverStartsAOnceAgain() throws TimeoutException {
    provider.apply("workloads.migrate", null, shell("echo ran >> " + data.resolve("runs.txt"))).await(TIMEOUT);

    vertx.timer(1500).await(TIMEOUT);

    assertThat(process("weather/migrate").getRestarts()).isZero();
    assertThat(data.resolve("runs.txt")).hasContent("ran");
  }

  @Test
  void neverStartsAFailedOnceAgain() throws TimeoutException {
    catchThrowable(() -> provider.apply("workloads.migrate", null, shell("echo ran >> " + data.resolve("runs.txt")
        + "; exit 3")).await(TIMEOUT));

    vertx.timer(1500).await(TIMEOUT);

    assertThat(process("weather/migrate").getRestarts()).isZero();
    assertThat(data.resolve("runs.txt")).hasContent("ran");
  }

  @Test
  void runsAWorkloadOnceWithItsVariablesInItsDataFolder() throws TimeoutException, IOException {
    JsonObject keys = shell("echo \"$PORT|$DATA_DIR|$CLOUDEKO_ENVIRONMENT|$GREETING\" > env.txt").put("env",
        new JsonObject().put("GREETING", "hi"));

    JsonObject attributes = provider.apply("workloads.migrate", null, keys).await(TIMEOUT);

    assertThat(attributes).isEqualTo(new JsonObject().put("data", data + "/workloads/migrate").put("stop", "10s").put(
        "exit", 0));
    assertThat(Files.readString(data.resolve("workloads/migrate/env.txt"))).isEqualTo("|" + data
        + "/workloads/migrate|dev|hi\n");
  }

  @Test
  void runsInTheFolderOfItsDir() throws TimeoutException, IOException {
    provider.apply("workloads.migrate", null, shell("pwd > " + data.resolve("pwd.txt")).put("dir", ".")).await(
        TIMEOUT);

    assertThat(Files.readString(data.resolve("pwd.txt"))).isEqualTo(project + "\n");
  }

  @Test
  void failsWhenAOnceExitsWithAnotherCode() {
    assertThat(catchThrowable(() -> provider.apply("workloads.migrate", null, shell("exit 3")).await(TIMEOUT)))
        .isInstanceOf(IllegalStateException.class).hasMessage("workloads.migrate exited with code 3.");
  }

  @Test
  void failsOnAProgramThatIsNotAnAbsolutePath() {
    JsonObject keys = shell("").put("command", new JsonArray().add("sh"));

    assertThat(catchThrowable(() -> provider.apply("workloads.migrate", null, keys).await(TIMEOUT))).isInstanceOf(
        IllegalStateException.class).hasMessage("workloads.migrate runs sh, which is not an absolute path.");
  }

  @Test
  void failsOnAProgramThatDoesNotExist() {
    JsonObject keys = shell("").put("command", new JsonArray().add("/no/such/program"));

    assertThat(catchThrowable(() -> provider.apply("workloads.migrate", null, keys).await(TIMEOUT))).isInstanceOf(
        IllegalStateException.class).hasMessageStartingWith("workloads.migrate cannot start: ");
  }

  @Test
  void keepsItsPortsWhenItIsReplaced() throws TimeoutException {
    JsonObject prior = provider.apply("workloads.web", null, server()).await(TIMEOUT);

    provider.delete("workloads.web", prior).await(TIMEOUT);
    JsonObject replaced = provider.apply("workloads.web", prior, server().put("env", new JsonObject().put("GREETING",
        "again"))).await(TIMEOUT);

    assertThat(replaced.getJsonObject("ports")).isEqualTo(prior.getJsonObject("ports"));
    assertThat(replaced.getLong("pid")).isNotEqualTo(prior.getLong("pid"));
    assertThat(get(replaced.getJsonObject("ports").getInteger("http"))).isEqualTo("again");
  }

  @Test
  void readsAWorkloadWhileItRuns() throws TimeoutException {
    JsonObject prior = provider.apply("workloads.web", null, server()).await(TIMEOUT);

    assertThat(provider.read("workloads.web", prior).await(TIMEOUT)).isEqualTo(prior);
    provider.delete("workloads.web", prior).await(TIMEOUT);
    assertThat(provider.read("workloads.web", prior).await(TIMEOUT)).isNull();
  }

  @Test
  void readsAOnceThatSucceeded() throws TimeoutException {
    JsonObject prior = provider.apply("workloads.migrate", null, shell("true")).await(TIMEOUT);

    assertThat(provider.read("workloads.migrate", prior).await(TIMEOUT)).isEqualTo(prior);
  }

  @Test
  void readsAnAlwaysThatExitedAsItWas() throws TimeoutException {
    JsonObject prior = provider.apply("workloads.web", null, server()).await(TIMEOUT);
    supervisor.stopProcess(StopProcessRequest.newBuilder().setId("weather/web")
        .setTimeout(Duration.newBuilder().setSeconds(5)).build()).await(TIMEOUT);

    assertThat(provider.read("workloads.web", prior).await(TIMEOUT)).isEqualTo(prior);
  }

  @Test
  void readsNothingOfAWorkloadTheSupervisorNoLongerHas() throws TimeoutException {
    JsonObject prior = provider.apply("workloads.web", null, server()).await(TIMEOUT);
    supervisor.stopProcess(StopProcessRequest.newBuilder().setId("weather/web")
        .setTimeout(Duration.newBuilder().setSeconds(5)).build()).await(TIMEOUT);
    supervisor.removeProcess(RemoveProcessRequest.newBuilder().setId("weather/web").build()).await(TIMEOUT);

    assertThat(provider.read("workloads.web", prior).await(TIMEOUT)).isNull();
  }

  @Test
  void deletesAWorkloadAndOneThatIsGone() throws TimeoutException {
    JsonObject prior = provider.apply("workloads.web", null, server().put("stop", "2s")).await(TIMEOUT);

    provider.delete("workloads.web", prior).await(TIMEOUT);
    provider.delete("workloads.web", prior).await(TIMEOUT);

    assertThat(prior.getString("stop")).isEqualTo("2s");
    assertThat(processes()).isEmpty();
  }
}
