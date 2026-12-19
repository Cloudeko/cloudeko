package dev.cloudeko.engine.tests.engine;

import dev.cloudeko.engine.Application;
import dev.cloudeko.engine.Change;
import dev.cloudeko.engine.Engine;
import dev.cloudeko.engine.EngineOptions;
import dev.cloudeko.engine.Environment;
import dev.cloudeko.engine.impl.EngineImpl;
import dev.cloudeko.kms.KeyManagementService;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
public abstract class EngineTest {

  protected static final Duration TIMEOUT = Duration.ofSeconds(30);

  @TempDir
  protected Path project;
  @TempDir
  protected Path services;
  protected Vertx vertx;
  protected final List<String> calls = new ArrayList<>();
  protected final Map<String, FakeProvider> providers = new LinkedHashMap<>();

  @BeforeEach
  void copyExample(Vertx vertx) throws IOException, TimeoutException {
    this.vertx = vertx;
    vertx.deployVerticle(KeyManagementService.create(services.resolve("kms"), services.resolve("kms.sock"))).await(
        TIMEOUT);
    for (String file : List.of("cloudeko.yaml", "dev.vars.yaml", "staging.vars.yaml", "production.vars.yaml")) {
      Files.copy(Path.of("..", "examples", "weather", file), project.resolve(file));
    }
    for (String section : List.of("artifacts", "builds", "files", "secrets", "workloads")) {
      providers.put(section, new FakeProvider(section, calls));
    }
  }

  protected EngineOptions options() {
    return new EngineOptions().setProjectFolder(project.toString()).setDataFolder(project.resolve(".cloudeko")
        .toString()).setSupervisorSocket("supervisor.sock").setArtifactsSocket("artifacts.sock").setKmsSocket(
            services.resolve("kms.sock").toString());
  }

  protected Engine engine() {
    return new EngineImpl(options(), (vertx, clients, application, environment) -> List.copyOf(providers.values()));
  }

  protected Application deploy() throws TimeoutException {
    Engine engine = engine();
    vertx.deployVerticle(engine).await(TIMEOUT);
    return engine.getApplication();
  }

  protected Environment environment(String name) throws TimeoutException {
    return deploy().environment(name);
  }

  protected void edit(String file, String text, String replacement) throws IOException {
    String content = Files.readString(project.resolve(file));
    if (!content.contains(text)) {
      throw new IllegalArgumentException(file + " has no " + text);
    }
    Files.writeString(project.resolve(file), content.replace(text, replacement));
  }

  protected int append(String file, String text) throws IOException {
    int line = Files.readAllLines(project.resolve(file)).size() + 1;
    Files.writeString(project.resolve(file), Files.readString(project.resolve(file)) + text);
    return line;
  }

  protected JsonObject state() throws IOException {
    return new JsonObject(Files.readString(project.resolve(".cloudeko/state.json")));
  }

  protected List<String> addresses(List<Change> changes) {
    return changes.stream().map(Change::getAddress).toList();
  }

  protected Change change(List<Change> changes, String address) {
    return changes.stream().filter(change -> change.getAddress().equals(address)).findFirst().orElseThrow();
  }

  protected String machine() {
    String os = System.getProperty("os.name").toLowerCase();
    String arch = System.getProperty("os.arch");
    return "{os=" + (os.startsWith("windows") ? "windows" : os) + ", arch=" + switch (arch) {
      case "amd64", "x86_64" -> "x64";
      case "aarch64" -> "arm64";
      default -> arch;
    } + "}";
  }
}
