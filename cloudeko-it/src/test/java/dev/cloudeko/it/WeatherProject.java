package dev.cloudeko.it;

import dev.cloudeko.model.EnvironmentDefinition;
import dev.cloudeko.model.EnvironmentMode;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.Selector;
import dev.cloudeko.model.VariableDefinition;
import dev.cloudeko.model.annotation.HttpReadyCheck;
import dev.cloudeko.model.annotation.SocketReadyCheck;
import dev.cloudeko.model.resource.Artifact;
import dev.cloudeko.model.resource.Build;
import dev.cloudeko.model.resource.Secret;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Select;
import dev.cloudeko.model.value.SelfReference;
import dev.cloudeko.model.value.Text;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueList;
import dev.cloudeko.model.value.ValueType;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class WeatherProject extends Project {

  private static final String JAVA = "https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25.0.5.1%2B2/";
  private static final String NODE = "https://nodejs.org/dist/v26.15.0/";
  private static final String TRAEFIK = "https://github.com/traefik/traefik/releases/download/v3.5.3/";
  private static final String RELEASES = "https://github.com/Cloudeko/";

  private final Selector linuxX64 = new Selector(Map.of("os", Set.of("linux"), "arch", Set.of("x64")));
  private final Selector linuxArm64 = new Selector(Map.of("os", Set.of("linux"), "arch", Set.of("arm64")));
  private final Selector windowsX64 = new Selector(Map.of("os", Set.of("windows"), "arch", Set.of("x64")));
  private final Selector windows = new Selector(Map.of("os", Set.of("windows")));
  private final SelfReference<String> data = new SelfReference<>("data", ValueType.TEXT);
  private final SelfReference<String> runtime = new SelfReference<>("runtime", ValueType.TEXT);

  WeatherProject() {
    setName("weather").setVersion(System.getProperty("cloudeko.version"));
    addLabel("os", List.of("linux", "windows")).addLabel("arch", List.of("x64", "arm64"));
    addTarget(Map.of("os", "linux", "arch", "x64")).addTarget(Map.of("os", "linux", "arch", "arm64")).addTarget(Map.of(
        "os", "windows", "arch", "x64"));
    VariableDefinition units = new VariableDefinition("units", "imperial");
    VariableDefinition memory = new VariableDefinition("memory", "128m");
    VariableDefinition favouritesUrl = new VariableDefinition("favourites-url", "sqlite:favourites.db");
    VariableDefinition favouritesPassword = new VariableDefinition("favourites-password", "");
    addVariable(units).addVariable(memory).addVariable(favouritesUrl).addVariable(favouritesPassword);
    Secret password = new Secret("favourites-password").setDescription(
        "The password of the favourites database in production");
    password.setWhen(new Selector(Map.of("env", Set.of("production"))));
    addEnvironment(new EnvironmentDefinition("dev", EnvironmentMode.LIVE, Map.of("memory", new Literal<>("256m"))));
    addEnvironment(new EnvironmentDefinition("staging", EnvironmentMode.IMMUTABLE, Map.of("units", new Literal<>(
        "metric"))));
    addEnvironment(new EnvironmentDefinition("production", EnvironmentMode.IMMUTABLE, Map.of("units", new Literal<>(
        "metric"), "memory", new Literal<>("512m"), "favourites-url",
        new Literal<>(
            "postgresql://db.internal:5432/weather"),
        "favourites-password", new Text("%s", password.getValue()))));
    add(password);
    Artifact java = new Artifact("java").setStrip(1).setUrl(download(
        JAVA + "OpenJDK25U-jdk_x64_linux_hotspot_25.0.5.1_2.tar.gz",
        JAVA + "OpenJDK25U-jdk_aarch64_linux_hotspot_25.0.5.1_2.tar.gz",
        JAVA + "OpenJDK25U-jdk_x64_windows_hotspot_25.0.5.1_2.zip"));
    Artifact node = new Artifact("node").setStrip(1).setUrl(download(NODE + "node-v26.15.0-linux-x64.tar.xz",
        NODE + "node-v26.15.0-linux-arm64.tar.xz", NODE + "node-v26.15.0-win-x64.zip"));
    Artifact traefik = new Artifact("traefik").setUrl(download(TRAEFIK + "traefik_v3.5.3_linux_amd64.tar.gz",
        TRAEFIK + "traefik_v3.5.3_linux_arm64.tar.gz", TRAEFIK + "traefik_v3.5.3_windows_amd64.zip"));
    Artifact state = new Artifact("cloudeko-state").setUrl(release("cloudeko-state"));
    Artifact pubsub = new Artifact("cloudeko-pubsub").setUrl(release("cloudeko-pubsub"));
    Build packages = new Build("frontend-packages").setDir("frontend")
        .setPath(new Select<List<String>>().when(windows, new ValueList<String>().add(node.getDir())).setDefault(
            new ValueList<String>().add(node.getDir().concat("/bin"))))
        .setCommand(List.of("npm", "ci"))
        .setInputs(List.of("package.json", "package-lock.json"))
        .setOutputs(List.of("node_modules/**"));
    Build frontend = new Build("frontend").setDir(".")
        .setPath(new Select<List<String>>().when(windows, new ValueList<String>().add(packages.getDir().concat(
            "/node_modules/.bin")).add(node.getDir())).setDefault(new ValueList<String>().add(packages.getDir()
                .concat("/node_modules/.bin")).add(node.getDir().concat("/bin"))))
        .setEnv("NODE_PATH", packages.getDir().concat("/node_modules"))
        .setCommand(List.of("npm", "--prefix", "frontend", "run", "build"))
        .setInputs(List.of("frontend/package.json", "frontend/buf.gen.yaml", "frontend/server.js", "frontend/src/**",
            "frontend/public/**", "weather/src/main/proto/**"))
        .setOutputs(List.of("frontend/dist/**"));
    Artifact proxyConfig = new Artifact("proxy-config").setPath("proxy");
    List.of(java, node, traefik, state, pubsub, proxyConfig).forEach(this::add);
    Build jar = new Build("weather-jar").setDir("weather").setCommand(List.of("mvn", "-q", "package")).setOutputs(
        List.of("target/weather.jar"));
    add(jar).add(packages).add(frontend);
    Workload stateService = service("state", state);
    Workload pubsubService = service("pubsub", pubsub);
    Workload migrate = new Workload("migrate-weather").setRun("once")
        .setCommand(platform(java, "/bin/java", new Literal<>("-jar"), jar.getDir().concat("/target/weather.jar"),
            new Literal<>("migrate")))
        .setEnv("FAVOURITES_URL", favouritesUrl.getReference())
        .setEnv("FAVOURITES_PASSWORD", favouritesPassword.getReference());
    Workload weather = new Workload("weather").setRun("always").waitFor(migrate)
        .setCommand(platform(java, "/bin/java", new Text("-Xmx%s", memory.getReference()), new Literal<>("-jar"), jar
            .getDir().concat("/target/weather.jar")))
        .setEnv("PORT", "8081")
        .setEnv("WEATHER_UNITS", units.getReference())
        .setEnv("WEATHER_UPSTREAM", "https://api.open-meteo.com")
        .setEnv("STATE_SOCKET", stateService.getRuntime().concat("/state.sock"))
        .setEnv("PUBSUB_SOCKET", pubsubService.getRuntime().concat("/pubsub.sock"))
        .setEnv("FAVOURITES_URL", favouritesUrl.getReference())
        .setEnv("FAVOURITES_PASSWORD", favouritesPassword.getReference())
        .setReady(new HttpReadyCheck(new Literal<>("http://127.0.0.1:8081/ready")));
    Workload frontendService = new Workload("frontend").setRun("always").waitFor(weather).setDir(frontend.getDir()
        .concat("/frontend/dist"))
        .setCommand(new Select<List<String>>().when(windows, nodeCommand(node, "/node.exe")).setDefault(nodeCommand(
            node, "/bin/node")))
        .setEnv(Map.of("NO_COLOR", "1", "PORT", "8082"))
        .setReady(new HttpReadyCheck(new Literal<>("http://127.0.0.1:8082/healthz")));
    Workload proxy = new Workload("proxy").setRun("always").waitFor(frontendService)
        .setCommand(platform(traefik, "/traefik", new Literal<>("--entryPoints.web.address=:8080"),
            new Text("--providers.file.filename=%s/routes.yaml",
                proxyConfig.getDir())))
        .setReady(new HttpReadyCheck(new Literal<>("http://127.0.0.1:8080/healthz")));
    List.of(stateService, pubsubService, migrate, weather, frontendService, proxy).forEach(this::add);
  }

  private Select<String> download(String linuxX64Url, String linuxArm64Url, String windowsX64Url) {
    return new Select<String>().when(linuxX64, linuxX64Url).when(linuxArm64, linuxArm64Url).when(windowsX64,
        windowsX64Url);
  }

  private Select<String> release(String service) {
    String folder = RELEASES + service + "/releases/download/v0.1.0/" + service;
    return download(folder + "-linux-x64.tar.gz", folder + "-linux-arm64.tar.gz", folder + "-windows-x64.zip");
  }

  private Workload service(String name, Artifact binary) {
    String program = "/cloudeko-" + name;
    return new Workload(name).setRun("always")
        .setCommand(platform(binary, program, data, runtime.concat("/" + name + ".sock")))
        .setReady(new SocketReadyCheck(runtime.concat("/" + name + ".sock")));
  }

  @SafeVarargs
  private Select<List<String>> platform(Artifact binary, String program, Value<? extends String>... arguments) {
    ValueList<String> onWindows = new ValueList<String>().add(binary.getDir().concat(program + ".exe"));
    ValueList<String> elsewhere = new ValueList<String>().add(binary.getDir().concat(program));
    for (Value<? extends String> argument : arguments) {
      onWindows.add(argument);
      elsewhere.add(argument);
    }
    return new Select<List<String>>().when(windows, onWindows).setDefault(elsewhere);
  }

  private ValueList<String> nodeCommand(Artifact node, String program) {
    return new ValueList<String>().add(node.getDir().concat(program)).add("server.js");
  }
}
