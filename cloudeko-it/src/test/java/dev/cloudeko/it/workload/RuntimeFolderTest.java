package dev.cloudeko.it.workload;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.it.OrchestratorDeployer;
import dev.cloudeko.orchestrator.Environment;
import io.vertx.junit5.VertxExtension;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class RuntimeFolderTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

  private static final String SERVER = """
      import java.net.StandardProtocolFamily;
      import java.net.UnixDomainSocketAddress;
      import java.nio.channels.ServerSocketChannel;
      import java.nio.file.Files;
      import java.nio.file.Path;

      public class Server {
        public static void main(String[] arguments) throws Exception {
          Path path = Path.of(arguments[0]);
          Files.deleteIfExists(path);
          try (ServerSocketChannel server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)) {
            server.bind(UnixDomainSocketAddress.of(path));
            while (true) {
              server.accept().close();
            }
          }
        }
      }
      """;

  private static final String CONFIG = """
      name: sockets
      version: 1.0.0
      labels: {os: [linux, mac os x, windows], arch: [x64, arm64]}
      targets: [{os: linux, arch: x64}, {os: linux, arch: arm64}, {os: mac os x, arch: x64},
        {os: mac os x, arch: arm64}, {os: windows, arch: x64}, {os: windows, arch: arm64}]
      environments:
        dev: {mode: live, values: dev.vars.yaml}
        staging: {mode: live, values: dev.vars.yaml}
      variables:
        java: {type: string}
      artifacts:
        app: {path: app}
      workloads:
        server:
          run: always
          command: ["${var.java}", "${artifacts.app.dir}/Server.java", "${self.runtime}/server.sock"]
          ready: {socket: "${self.runtime}/server.sock"}
        client:
          run: once
          command: [/bin/sh, -c, "echo $SERVER_SOCKET > ${self.runtime}/seen.txt"]
          env: {SERVER_SOCKET: "${workloads.server.runtime}/server.sock"}
      """;

  private ProjectFolder write(ProjectFolder project) {
    return project.config(CONFIG).file("app/Server.java", SERVER).file("dev.vars.yaml", "java: " + JAVA + "\n");
  }

  private Environment apply(ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services,
      String environment) throws TimeoutException {
    Environment applied = orchestrators.deploy(write(project), services).environment(environment);
    applied.plan().update().compose(applied::apply).await(TIMEOUT);
    return applied;
  }

  @Test
  void resolvesTheRuntimeFolderOfTheWorkloadItselfAndOfAnotherWorkload(ProjectFolder project,
      OrchestratorDeployer orchestrators, ServiceDeployment services) throws TimeoutException {
    apply(project, orchestrators, services, "dev");

    assertThat(project.getRuntimeFolder().resolve("dev/client/seen.txt")).hasContent(project.getRuntimeFolder()
        .resolve("dev/server/server.sock").toString());
    assertThat(project.state("dev").getJsonObject("resources").getJsonObject("workloads.server").getJsonObject(
        "attributes").getString("runtime")).isEqualTo(project.getRuntimeFolder().resolve("dev/server").toString());
  }

  @Test
  void opensTheSocketOfAWorkloadInItsRuntimeFolderAndKeepsItsDataFolderForData(ProjectFolder project,
      OrchestratorDeployer orchestrators, ServiceDeployment services) throws TimeoutException {
    apply(project, orchestrators, services, "dev");

    assertThat(project.getRuntimeFolder().resolve("dev/server/server.sock")).exists();
    assertThat(project.getDataFolder().resolve("environments/dev/workloads/server")).isEmptyDirectory();
  }

  @Test
  void removesTheRuntimeFolderWhenTheWorkloadStops(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    Environment dev = apply(project, orchestrators, services, "dev");

    dev.workload("server").stop().await(TIMEOUT);

    assertThat(project.getRuntimeFolder().resolve("dev/server")).doesNotExist();
    assertThat(project.getRuntimeFolder().resolve("dev/client/seen.txt")).exists();
    assertThat(project.getDataFolder().resolve("environments/dev/workloads/server")).isDirectory();
  }

  @Test
  void createsTheRuntimeFolderAgainWhenTheWorkloadStartsAgain(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    Environment dev = apply(project, orchestrators, services, "dev");
    dev.workload("server").stop().await(TIMEOUT);

    dev.workload("server").start().await(TIMEOUT);

    assertThat(project.getRuntimeFolder().resolve("dev/server/server.sock")).exists();
  }

  @Test
  void removesEveryRuntimeFolderWhenTheEnvironmentStops(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    Environment dev = apply(project, orchestrators, services, "dev");

    dev.stop().await(TIMEOUT);

    assertThat(project.getRuntimeFolder().resolve("dev")).doesNotExist();
  }

  @Test
  void removesEveryRuntimeFolderWhenTheEnvironmentIsDestroyed(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    Environment dev = apply(project, orchestrators, services, "dev");

    dev.plan().destroy().compose(dev::apply).await(TIMEOUT);

    assertThat(project.getRuntimeFolder().resolve("dev")).doesNotExist();
    assertThat(project.getRuntimeFolder()).isDirectory();
  }

  @Test
  void givesEachEnvironmentItsOwnRuntimeFolders(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    apply(project, orchestrators, services, "dev");
    Environment staging = orchestrators.deploy(project, services).environment("staging");

    staging.plan().update().compose(staging::apply).await(TIMEOUT);

    assertThat(project.getRuntimeFolder().resolve("dev/server/server.sock")).exists();
    assertThat(project.getRuntimeFolder().resolve("staging/server/server.sock")).exists();
    assertThat(project.getRuntimeFolder().resolve("staging/client/seen.txt")).hasContent(project.getRuntimeFolder()
        .resolve("staging/server/server.sock").toString());
  }

  @Test
  void runsAProjectWhosePathIsTooLongForASocketInItsDataFolder(ProjectFolder project,
      OrchestratorDeployer orchestrators, ServiceDeployment services) throws Exception {
    ProjectFolder deep = write(new ProjectFolder(Files.createDirectories(project.getFolder().resolve("p".repeat(
        100)))));
    Environment dev = orchestrators.deploy(orchestrators.options(deep, services).setRuntimeFolder(project
        .getRuntimeFolder().toString())).environment("dev");

    dev.plan().update().compose(dev::apply).await(TIMEOUT);

    assertThat(deep.getDataFolder().resolve("environments/dev/workloads/server/server.sock").toString())
        .hasSizeGreaterThan(106);
    assertThat(project.getRuntimeFolder().resolve("dev/server/server.sock")).exists();
  }
}
