package dev.cloudeko.engine.tests.config;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.engine.EnvironmentMode;
import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.EnvironmentDefinition;
import dev.cloudeko.engine.config.internal.Expression;
import dev.cloudeko.engine.config.internal.ExpressionCompiler;
import dev.cloudeko.engine.config.internal.Node;
import dev.cloudeko.engine.config.internal.Reference;
import dev.cloudeko.engine.config.internal.Resource;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WeatherExampleTest extends ConfigTest {

  private final String example = "../examples/weather/cloudeko.yaml";
  private Config config;

  @BeforeEach
  void readExample() throws TimeoutException {
    config = reader.read(example).await(TIMEOUT);
  }

  private JsonObject keys(String address, Target target) {
    return config.resourcesByAddress().get(address).resolve(target);
  }

  private Node.Mapping keysWithLocations(String address, Target target) {
    return config.resourcesByAddress().get(address).keys().resolve(target, address).asMapping(address);
  }

  private List<Object> command(String workload, Target target) {
    return keys("workloads." + workload, target).getJsonArray("command").getList();
  }

  private Map<String, Node> values(String environment) throws TimeoutException {
    return reader.readValues("../examples/weather/" + config.environments().get(environment).values()).await(
        TIMEOUT);
  }

  @Test
  void readsTheApplication() {
    assertThat(config.name()).isEqualTo("weather");
    assertThat(config.version()).isEqualTo("1.0.0");
    assertThat(config.labels()).containsOnlyKeys("os", "arch", "env");
    assertThat(config.labels().get("env")).containsExactly("dev", "staging", "production");
    assertThat(config.targets()).containsExactly(new Target().addLabel("os", "linux").addLabel("arch", "x64"),
        new Target().addLabel("os", "linux").addLabel("arch", "arm64"), new Target().addLabel("os", "windows")
            .addLabel("arch", "x64"));
    assertThat(config.environments().values()).extracting(EnvironmentDefinition::mode).containsExactly(EnvironmentMode.LIVE,
        EnvironmentMode.IMMUTABLE, EnvironmentMode.IMMUTABLE);
    assertThat(config.environments().get("production").values()).isEqualTo("production.vars.yaml");
    assertThat(config.variables()).containsOnlyKeys("units", "memory", "favourites-url", "favourites-password");
    assertThat(config.resourcesByAddress().keySet()).containsExactly("secrets.favourites-password", "artifacts.java",
        "artifacts.node", "artifacts.traefik", "artifacts.cloudeko-state", "artifacts.frontend", "builds.weather-jar",
        "builds.frontend-modules", "files.routes", "workloads.state", "workloads.migrate-weather", "workloads.weather",
        "workloads.frontend",
        "workloads.proxy");
  }

  @Test
  void keepsThePasswordSecretToProduction() {
    Resource secret = config.resourcesByAddress().get("secrets.favourites-password");

    assertThat(secret.isCompatible(target("linux", "x64", "production"))).isTrue();
    assertThat(secret.isCompatible(target("linux", "x64", "staging"))).isFalse();
    assertThat(secret.isCompatible(target("windows", "x64", "dev"))).isFalse();
  }

  @Test
  void migratesBeforeTheWeatherServiceWithTheSameJar() {
    Target target = target("linux", "x64", "dev");
    JsonObject migrate = keys("workloads.migrate-weather", target);

    assertThat(migrate.getString("run")).isEqualTo("once");
    assertThat(migrate.getJsonArray("command")).isEqualTo(new JsonArray().add("${artifacts.java.dir}/bin/java").add(
        "-jar").add("${builds.weather-jar.output}").add("migrate"));
    assertThat(command("weather", target)).containsExactly("${artifacts.java.dir}/bin/java", "-Xmx${var.memory}",
        "-jar", "${builds.weather-jar.output}");
    assertThat(keys("workloads.weather", target).getJsonArray("wait_for")).isEqualTo(new JsonArray().add(
        "workloads.migrate-weather"));
    assertThat(keys("workloads.migrate-weather", target("windows", "x64", "dev")).getJsonArray("command").getString(
        0)).isEqualTo("${artifacts.java.dir}/bin/java.exe");
  }

  @Test
  void validatesForEveryTargetAndEnvironment() throws TimeoutException {
    List<Target> validated = new ArrayList<>();
    for (String environment : config.environments().keySet()) {
      Map<String, Node> values = values(environment);
      for (Target platform : config.targets()) {
        Target target = new Target(platform).addLabel("env", environment);
        validator(config).validate(target, values).await(TIMEOUT);
        validated.add(target);
      }
    }

    assertThat(validated).hasSize(9);
  }

  @ParameterizedTest
  @CsvSource({ "linux, x64, OpenJDK25U-jdk_x64_linux_hotspot_25.0.5.1_2.tar.gz, node-v26.15.0-linux-x64.tar.xz",
      "linux, arm64, OpenJDK25U-jdk_aarch64_linux_hotspot_25.0.5.1_2.tar.gz, node-v26.15.0-linux-arm64.tar.xz",
      "windows, x64, OpenJDK25U-jdk_x64_windows_hotspot_25.0.5.1_2.zip, node-v26.15.0-win-x64.zip" })
  void resolvesTheUrlOfEachArtifactForEachTarget(String os, String arch, String java, String node) {
    Target target = target(os, arch, "production");

    assertThat(keys("artifacts.java", target).getString("url")).endsWith("/" + java);
    assertThat(keys("artifacts.node", target).getString("url")).endsWith("/" + node);
    assertThat(keys("artifacts.java", target).getInteger("strip")).isEqualTo(1);
  }

  @Test
  void resolvesTheCommandOfEachWorkloadForEachOs() {
    Target linux = target("linux", "arm64", "dev");
    Target windows = target("windows", "x64", "dev");

    assertThat(command("weather", linux)).containsExactly("${artifacts.java.dir}/bin/java", "-Xmx${var.memory}",
        "-jar", "${builds.weather-jar.output}");
    assertThat(command("weather", windows).getFirst()).isEqualTo("${artifacts.java.dir}/bin/java.exe");
    assertThat(command("frontend", linux)).containsExactly("${artifacts.node.dir}/bin/node", "server.js");
    assertThat(command("frontend", windows)).containsExactly("${artifacts.node.dir}/node.exe", "server.js");
    assertThat(command("state", windows).getFirst()).isEqualTo("${artifacts.cloudeko-state.dir}/cloudeko-state.exe");
    assertThat(command("proxy", linux).getFirst()).isEqualTo("${artifacts.traefik.dir}/traefik");
  }

  @Test
  void readsTheValuesOfEachEnvironment() throws TimeoutException {
    assertThat(values("dev")).containsOnlyKeys("memory");
    assertThat(values("staging")).containsOnlyKeys("units");
    assertThat(values("production")).containsOnlyKeys("units", "memory", "favourites-url", "favourites-password");
  }

  @Test
  void compilesThePasswordOfProductionAsAReferenceToItsSecret() throws TimeoutException {
    Node password = values("production").get("favourites-password");
    Expression expression = compiler(config).compile(password.asText("password"), password.location(), null);

    assertThat(expression.getReferences()).containsExactly(new Reference.ResourceReference(
        "secrets.favourites-password", "value"));
    assertThat(expression.evaluate(Map.of(new Reference.ResourceReference("secrets.favourites-password", "value"),
        "made-up"))).isEqualTo("made-up");
  }

  @Test
  void evaluatesTheCommandOfWeatherWithTheMemoryOfProduction() throws TimeoutException {
    ExpressionCompiler compiler = compiler(config);
    Node memory = keysWithLocations("workloads.weather", target("linux", "x64", "production")).entries().get("command")
        .asSequence("command").items().get(1);

    assertThat(compiler.compile(memory.asText("memory"), memory.location(), "workloads").evaluate(Map.of(
        new Reference.VariableReference("memory"), values("production").get("memory").asText("memory")))).isEqualTo(
            "-Xmx512m");
  }

  @Test
  void evaluatesTheRoutesOfTheProxyWithTheUrlOfTheFrontend() {
    Node content = keysWithLocations("files.routes", target("linux", "x64", "dev")).entries().get("content");
    Expression expression = compiler(config).compile(content.asText("content"), content.location(), "files");

    assertThat(expression.getReferences()).containsExactly(new Reference.ResourceReference("workloads.frontend",
        "url"));
    assertThat(expression.evaluate(Map.of(new Reference.ResourceReference("workloads.frontend", "url"),
        "http://127.0.0.1:40200"))).asString().contains("{url: \"http://127.0.0.1:40200\"}").contains(
            "PathPrefix(`/`)");
  }

  @Test
  void writesTheRoutesUnderAYamlName() {
    assertThat(keys("files.routes", target("linux", "x64", "dev")).getString("name")).isEqualTo("routes.yaml");
  }

  @Test
  void installsTheModulesOfTheFrontendWithTheNodeOfTheArtifacts() {
    JsonObject linux = keys("builds.frontend-modules", target("linux", "arm64", "dev"));
    JsonObject windows = keys("builds.frontend-modules", target("windows", "x64", "production"));

    assertThat(linux.getString("dir")).isEqualTo("frontend");
    assertThat(linux.getJsonArray("command")).isEqualTo(new JsonArray().add("${artifacts.node.dir}/bin/node").add(
        "${artifacts.node.dir}/lib/node_modules/npm/bin/npm-cli.js").add("ci").add("--omit=dev"));
    assertThat(windows.getJsonArray("command").getString(1)).isEqualTo(
        "${artifacts.node.dir}/node_modules/npm/bin/npm-cli.js");
    assertThat(linux.getJsonArray("watch")).isEqualTo(new JsonArray().add("package.json").add("package-lock.json"));
    assertThat(linux.getString("output")).isEqualTo("node_modules/.package-lock.json");
  }

  @Test
  void takesTheFilesOfTheFrontendFromTheFolderItsModulesWereInstalledIn() {
    Node path = keysWithLocations("artifacts.frontend", target("linux", "x64", "dev")).entries().get("path");
    Expression expression = compiler(config).compile(path.asText("path"), path.location(), "artifacts");

    assertThat(expression.getReferences()).containsExactly(new Reference.ResourceReference("builds.frontend-modules",
        "output"));
    assertThat(expression.evaluate(Map.of(new Reference.ResourceReference("builds.frontend-modules", "output"),
        "/project/frontend/node_modules/.package-lock.json"))).isEqualTo(
            "/project/frontend/node_modules/.package-lock.json/../..");
  }

  @Test
  void hasTheProxyReadyOnceItAnswersItsPing() {
    JsonObject proxy = keys("workloads.proxy", target("linux", "x64", "dev"));

    assertThat(proxy.getJsonObject("ready")).isEqualTo(new JsonObject().put("http", "/ping").put("port", "web"));
    assertThat(command("proxy", target("windows", "x64", "dev"))).contains("--ping=true", "--ping.entryPoint=web");
  }

  @Test
  void compilesTheReadySocketOfStateAgainstItsOwnData() {
    Node socket = keysWithLocations("workloads.state", target("linux", "x64", "dev")).entries().get("ready").asMapping("ready")
        .entries().get("socket");
    Expression expression = compiler(config).compile(socket.asText("socket"), socket.location(), "workloads");

    assertThat(expression.getReferences()).isEqualTo(Set.of(new Reference.SelfReference("data")));
    assertThat(expression.evaluate(Map.of(new Reference.SelfReference("data"), "/data/state"))).isEqualTo(
        "/data/state/state.sock");
  }

  @Test
  void keepsTheFolderOfTheFrontendAsOneExpression() {
    Node folder = keysWithLocations("workloads.frontend", target("windows", "x64", "staging")).entries().get("dir");
    Expression expression = compiler(config).compile(folder.asText("dir"), folder.location(), "workloads");

    assertThat(expression.isText()).isTrue();
    assertThat(expression.evaluate(Map.of(new Reference.ResourceReference("artifacts.frontend", "dir"),
        "/artifacts/frontend"))).isEqualTo("/artifacts/frontend");
  }
}
