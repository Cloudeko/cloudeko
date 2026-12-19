package dev.cloudeko.engine.tests.services;

import dev.cloudeko.artifacts.ArtifactServer;
import dev.cloudeko.artifacts.api.v1.ArtifactServiceGrpcClient;
import dev.cloudeko.kms.KeyManagementService;
import dev.cloudeko.kms.api.v1.KeyServiceGrpcClient;
import dev.cloudeko.supervisor.Supervisor;
import dev.cloudeko.supervisor.api.v1.ProcessServiceGrpcClient;
import io.vertx.core.Vertx;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.GrpcClient;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
public abstract class ServiceTest {

  protected static final Duration TIMEOUT = Duration.ofSeconds(60);
  protected static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

  @TempDir
  protected Path folder;
  protected Path project;
  protected Path data;
  protected Vertx vertx;
  protected ProcessServiceGrpcClient supervisor;
  protected ArtifactServiceGrpcClient artifacts;
  protected KeyServiceGrpcClient keys;

  @BeforeEach
  void startServices(Vertx vertx) throws IOException, TimeoutException {
    this.vertx = vertx;
    folder = folder.toRealPath();
    project = Files.createDirectories(folder.resolve("project"));
    data = folder.resolve("data");
    Path services = Files.createDirectories(folder.resolve("services"));
    Path servicesFile = Files.writeString(services.resolve("services.yaml"), "{}\n");
    vertx.deployVerticle(Supervisor.create(servicesFile, services.resolve("supervisor"), services.resolve(
        "supervisor.sock"))).await(TIMEOUT);
    vertx.deployVerticle(ArtifactServer.create(services.resolve("artifacts"), services.resolve("artifacts.sock"), Map
        .of())).await(TIMEOUT);
    vertx.deployVerticle(KeyManagementService.create(services.resolve("kms"), services.resolve("kms.sock"))).await(
        TIMEOUT);
    GrpcClient grpc = GrpcClient.client(vertx);
    supervisor = ProcessServiceGrpcClient.create(grpc, SocketAddress.domainSocketAddress(services.resolve(
        "supervisor.sock").toString()));
    artifacts = ArtifactServiceGrpcClient.create(grpc, SocketAddress.domainSocketAddress(services.resolve(
        "artifacts.sock").toString()));
    keys = KeyServiceGrpcClient.create(grpc, SocketAddress.domainSocketAddress(services.resolve("kms.sock")
        .toString()));
  }

  protected String socket(String service) {
    return folder.resolve("services").resolve(service + ".sock").toString();
  }
}
