package dev.cloudeko.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.tuple;

import dev.cloudeko.artifacts.api.v1.Artifact;
import dev.cloudeko.artifacts.api.v1.ListArtifactsRequest;
import dev.cloudeko.artifacts.api.v1.ListReferencesRequest;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.orchestrator.Workload;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.runtime.workload.WorkloadState;
import dev.cloudeko.supervisor.api.v1.ListProcessesRequest;
import dev.cloudeko.supervisor.api.v1.Process;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientResponse;
import io.vertx.core.http.RequestOptions;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class ApplicationTest {

  private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private String url;
  private HttpClient client;

  private List<Process> processes(ServiceDeployment services) throws TimeoutException {
    return services.getSupervisor().listProcesses(ListProcessesRequest.getDefaultInstance()).await(TIMEOUT)
        .getProcessesList().stream().filter(process -> process.getId().startsWith("hello/")).toList();
  }

  private List<String> artifactDigests(ServiceDeployment services) throws TimeoutException {
    return services.getArtifacts().listArtifacts(ListArtifactsRequest.getDefaultInstance()).await(TIMEOUT)
        .getArtifactsList().stream().map(Artifact::getDigest).toList();
  }

  private List<String> dataFilesContaining(ProjectFolder project, String text) throws IOException {
    try (Stream<Path> files = Files.walk(project.getDataFolder())) {
      return files.filter(Files::isRegularFile).filter(file -> {
        try {
          return Files.readString(file).contains(text);
        } catch (IOException failure) {
          return false;
        }
      }).map(Path::toString).toList();
    }
  }

  @Test
  void appliesEveryResourceAgainstTheServices(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services)
      throws TimeoutException, IOException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    dev.secret("token").set(Buffer.buffer("s3cret")).await(TIMEOUT);

    Plan plan = dev.plan().update().await(TIMEOUT);
    dev.apply(plan).await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(change -> change.getAddress().toString()).containsExactlyInAnyOrder(
        "artifacts.app", "builds.version", "secrets.token", "workloads.migrate", "workloads.web", "workloads.client");
    assertThat(dev.workload("web").status().await(TIMEOUT).getState()).isEqualTo(WorkloadState.RUNNING);
    assertThat(get()).isEqualTo("hello s3cret 1.0");
    assertThat(project.getDataFolder().resolve("environments/dev/workloads/migrate/migrated.txt")).hasContent("migrated");
    assertThat(project.getDataFolder().resolve("environments/dev/workloads/client/url.txt")).hasContent(url);
    assertThat(processes(services)).extracting(Process::getId).containsExactlyInAnyOrder("hello/dev/migrate", "hello/dev/web",
        "hello/dev/client");
  }

  @Test
  void plansNothingAfterAnApply(ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    dev.secret("token").set(Buffer.buffer("s3cret")).await(TIMEOUT);
    dev.plan().update().compose(dev::apply).await(TIMEOUT);

    assertThat(dev.plan().update().await(TIMEOUT).getChanges()).isEmpty();
  }

  @Test
  void neverWritesTheSecretOutsideTheFilesThatNeedIt(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services)
      throws TimeoutException, IOException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    dev.secret("token").set(Buffer.buffer("s3cret")).await(TIMEOUT);

    Plan plan = dev.plan().update().await(TIMEOUT);
    dev.apply(plan).await(TIMEOUT);

    assertThat(plan.getChanges()).allSatisfy(change -> assertThat(change.toJson().encode()).doesNotContain("s3cret"));
    assertThat(dataFilesContaining(project, "s3cret")).isEmpty();
  }

  @Test
  void replacesTheWorkloadWhenItsBuildChanged(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services)
      throws TimeoutException, IOException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    dev.secret("token").set(Buffer.buffer("s3cret")).await(TIMEOUT);
    dev.plan().update().compose(dev::apply).await(TIMEOUT);
    long pid = dev.workload("web").status().await(TIMEOUT).getPid();
    orchestrators.undeploy();
    Files.writeString(project.getFolder().resolve("build/VERSION"), "2.0\n");
    dev = orchestrators.deploy(project, services).environment("dev");

    Plan plan = dev.plan().update().await(TIMEOUT);
    dev.apply(plan).await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(change -> change.getAddress().toString(), ResourceChange::getAction)
        .containsExactly(tuple("builds.version", ChangeAction.UPDATE), tuple("workloads.web", ChangeAction.REPLACE));
    assertThat(dev.workload("web").status().await(TIMEOUT).getPid()).isNotEqualTo(pid);
    assertThat(get()).isEqualTo("hello s3cret 2.0");
    assertThat(project.getDataFolder().resolve("environments/dev/workloads/client/url.txt")).hasContent(url);
  }

  @Test
  void failsToPlanWithoutTheSecretAndNamesTheCommand(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    Throwable failure = catchThrowable(() -> dev.plan().update().await(TIMEOUT));

    assertThat(failure).hasMessageContaining("secrets.token has no value. Set one with cloudeko secret set token.");
  }

  @Test
  void destroysEverythingItApplied(ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    dev.secret("token").set(Buffer.buffer("s3cret")).await(TIMEOUT);
    dev.plan().update().compose(dev::apply).await(TIMEOUT);

    Plan plan = dev.plan().destroy().await(TIMEOUT);
    dev.apply(plan).await(TIMEOUT);

    assertThat(plan.getChanges()).hasSize(6).allMatch(change -> change.getAction() == ChangeAction.DELETE);
    assertThat(processes(services)).isEmpty();
    assertThat(services.getArtifacts().listReferences(ListReferencesRequest.getDefaultInstance()).await(TIMEOUT)
        .getReferencesList()).isEmpty();
    assertThat(dev.workloads().await(TIMEOUT)).isEmpty();
    assertThat(dev.secrets().await(TIMEOUT)).isEmpty();
  }

  @Test
  void leavesNothingOfItsWorkloadsAndBuildsInTheDataFolderAndKeepsTheDownloads(ProjectFolder project,
      OrchestratorDeployer orchestrators, ServiceDeployment services) throws TimeoutException, IOException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    dev.secret("token").set(Buffer.buffer("s3cret")).await(TIMEOUT);
    dev.plan().update().compose(dev::apply).await(TIMEOUT);
    List<String> downloads = artifactDigests(services);

    dev.plan().destroy().compose(dev::apply).await(TIMEOUT);

    assertThat(project.getDataFolder().resolve("environments/dev")).doesNotExist();
    assertThat(project.getDataFolder().resolve("cache")).doesNotExist();
    assertThat(project.getRuntimeFolder().resolve("dev")).doesNotExist();
    assertThat(downloads).isNotEmpty();
    assertThat(artifactDigests(services)).containsExactlyInAnyOrderElementsOf(downloads);
  }

  @Test
  void keepsItsStateForTheNextOrchestrator(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    dev.secret("token").set(Buffer.buffer("s3cret")).await(TIMEOUT);
    dev.plan().update().compose(dev::apply).await(TIMEOUT);

    dev = orchestrators.deploy(project, services).environment("dev");

    assertThat(dev.plan().update().await(TIMEOUT).getChanges()).isEmpty();
    assertThat(dev.workloads().await(TIMEOUT)).extracting(Workload::getName)
        .containsExactlyInAnyOrder("migrate", "web", "client");
  }

  @BeforeEach
  void createClient(Vertx vertx) {
    client = vertx.createHttpClient();
  }

  @BeforeEach
  void writeProject(ProjectFolder project) throws IOException {
    try (ServerSocket socket = new ServerSocket(0)) {
      url = "http://127.0.0.1:" + socket.getLocalPort();
      project.copy("hello").file("dev.vars.yaml", "java: " + JAVA + "\nport: " + socket.getLocalPort() + "\n");
    }
  }

  private String get() throws TimeoutException {
    return client.request(new RequestOptions().setAbsoluteURI(url)).compose(request -> request.send().compose(
        HttpClientResponse::body)).await(TIMEOUT).toString();
  }
}
