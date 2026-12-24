package dev.cloudeko.it.server;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.it.OrchestratorDeployer;
import dev.cloudeko.it.server.JsonClient.JsonResponse;
import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.server.OrchestratorServer;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientResponse;
import io.vertx.core.http.RequestOptions;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class UpdateServerTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private HttpClient httpClient;
  private UpdateProject project;
  private Environment dev;
  private String target;
  private JsonClient client;

  @BeforeEach
  void serve(Vertx vertx, ProjectFolder folder, OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws GeneralSecurityException, IOException, TimeoutException {
    httpClient = vertx.createHttpClient();
    project = new UpdateProject(vertx, folder);
    Application application = orchestrators.deploy(folder, services);
    dev = application.environment("dev");
    Map<String, String> labels = dev.getTarget().getLabels();
    target = labels.get("os") + "-" + labels.get("arch");
    String socket = Files.createDirectories(folder.getDataFolder()).resolve("cloudeko.sock").toString();
    orchestrators.getVertx().deployVerticle(OrchestratorServer.create(application, socket)).await(TIMEOUT);
    client = new JsonClient(vertx, socket);
  }

  private JsonObject install(String version) throws TimeoutException {
    return client
        .awaitOperation(client.post("/v1/environments/dev/updates/app:install", new JsonObject().put("version", version)));
  }

  private String get() throws TimeoutException {
    return httpClient.request(new RequestOptions().setAbsoluteURI(project.getUrl())).compose(request -> request.send()
        .compose(HttpClientResponse::body)).await(TIMEOUT).toString();
  }

  @Test
  void listsEveryVersionOfAPackageBeforeOneIsInstalled() throws GeneralSecurityException, TimeoutException {
    project.publishFeed(target, project.getKey());

    JsonResponse response = client.get("/v1/environments/dev/updates");

    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    JsonObject listed = response.toJson().getJsonArray("packages").getJsonObject(0);
    assertThat(listed.getString("name")).isEqualTo("app");
    assertThat(listed.getString("installedVersion", "")).isEmpty();
    assertThat(listed.getJsonArray("versions")).extracting(version -> ((JsonObject) version).getString("version"))
        .containsExactly("2", "1");
    assertThat(listed.getJsonArray("versions").getJsonObject(0).getString("notes")).isEqualTo("The second version");
    assertThat(listed.getJsonArray("versions").getJsonObject(0).getJsonObject("digests").getMap()).containsExactly(
        Map.entry(target, "sha256:" + project.findDigest("2")));
  }

  @Test
  void installsAVersionOfTheFeedAndRunsIt() throws GeneralSecurityException, TimeoutException {
    project.publishFeed(target, project.getKey());

    JsonObject operation = install("1");

    assertThat(operation.getString("state")).as(operation.encode()).isEqualTo("OPERATION_STATE_SUCCEEDED");
    assertThat(get()).isEqualTo("version 1");
    JsonObject listed = client.get("/v1/environments/dev/updates").toJson().getJsonArray("packages").getJsonObject(0);
    assertThat(listed.getString("installedVersion")).isEqualTo("1");
    assertThat(listed.getJsonArray("versions")).extracting(version -> ((JsonObject) version).getString("version"))
        .containsExactly("2");
  }

  @Test
  void installsANewerVersionThenRollsBackToTheOneBefore() throws GeneralSecurityException, TimeoutException {
    project.publishFeed(target, project.getKey());
    install("1");
    long first = dev.workload("app").status().await(TIMEOUT).getPid();

    JsonObject installed = install("2");
    String second = get();
    long secondPid = dev.workload("app").status().await(TIMEOUT).getPid();
    JsonObject rolledBack = client.awaitOperation(client.post("/v1/environments/dev/updates/app:rollback", new JsonObject()));

    assertThat(installed.getString("state")).as(installed.encode()).isEqualTo("OPERATION_STATE_SUCCEEDED");
    assertThat(second).isEqualTo("version 2");
    assertThat(secondPid).isNotEqualTo(first);
    assertThat(rolledBack.getString("state")).as(rolledBack.encode()).isEqualTo("OPERATION_STATE_SUCCEEDED");
    assertThat(get()).isEqualTo("version 1");
    assertThat(client.get("/v1/environments/dev/updates").toJson().getJsonArray("packages").getJsonObject(0).getString(
        "installedVersion")).isEqualTo("1");
    assertThat(dev.plan().update().await(TIMEOUT).getChanges()).isEmpty();
  }

  @Test
  void refusesAFeedWhoseSignatureDoesNotMatchTheKey() throws GeneralSecurityException, TimeoutException {
    project.publishFeed(target, KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPrivate());

    JsonResponse listed = client.get("/v1/environments/dev/updates");
    JsonResponse installed = client.post("/v1/environments/dev/updates/app:install", new JsonObject().put("version", "1"));

    assertThat(listed.statusCode()).isEqualTo(503);
    assertThat(listed.body()).contains("does not match the key of updates.");
    assertThat(installed.statusCode()).isEqualTo(503);
    assertThat(dev.workloads().await(TIMEOUT)).isEmpty();
  }

  @Test
  void refusesAVersionThatTheFeedDoesNotList() throws GeneralSecurityException, TimeoutException {
    project.publishFeed(target, project.getKey());

    JsonResponse response = client.post("/v1/environments/dev/updates/app:install", new JsonObject().put("version", "3"));

    assertThat(response.statusCode()).isEqualTo(404);
    assertThat(response.body()).contains("The update feed lists no version 3 of app.");
    assertThat(dev.workloads().await(TIMEOUT)).isEmpty();
  }

  @Test
  void refusesARollbackWithoutAnEarlierVersion() throws GeneralSecurityException, TimeoutException {
    project.publishFeed(target, project.getKey());
    install("1");

    JsonResponse response = client.post("/v1/environments/dev/updates/app:rollback", new JsonObject());

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("The environment keeps no version of app before the installed one");
    assertThat(get()).isEqualTo("version 1");
  }
}
