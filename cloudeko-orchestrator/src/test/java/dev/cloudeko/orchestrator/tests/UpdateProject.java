package dev.cloudeko.orchestrator.tests;

import dev.cloudeko.common.testing.ProjectFolder;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

final class UpdateProject {

  private static final String CONFIG = """
      name: test
      version: 1.0.0
      labels:
        os: [linux]
        arch: [x64]
      targets:
        - {os: linux, arch: x64}
      environments:
        production: {mode: live, values: production.vars.yaml}
      variables:
        weather-version: {type: string, default: "1.0.0"}
      artifacts:
        weather:
          url: https://releases.example.com/weather/${var.weather-version}/weather.jar
      workloads:
        weather:
          run: always
          command: [java, -jar, "${artifacts.weather.dir}/weather.jar"]
          env: {WEATHER_VERSION: "${var.weather-version}"}
          ready: {tcp: "127.0.0.1:8081"}
        frontend:
          run: always
          wait_for: [workloads.weather]
          command: [node, server.js]
          ready: {tcp: "127.0.0.1:8082"}
      """;

  private final UpdateFeedServer server;

  UpdateProject(UpdateFeedServer server) {
    this.server = server;
  }

  ProjectFolder write(ProjectFolder project) {
    return project.config(CONFIG + "updates:\n  feed: " + server.getFeed() + "\n  key: " + server.getKey()
        + "\n  packages:\n    weather: {artifact: artifacts.weather, version: var.weather-version}\n").file(
            "production.vars.yaml", "{}\n");
  }

  ProjectFolder writeWithoutUpdates(ProjectFolder project) {
    return project.config(CONFIG).file("production.vars.yaml", "{}\n");
  }

  JsonObject feed() {
    return new JsonObject().put("packages", new JsonObject().put("weather", new JsonArray()
        .add(version("1.2.0", "Hourly forecasts", "12"))
        .add(version("1.1.0", null, "11"))
        .add(new JsonObject().put("version", "1.3.0-windows").put("targets", new JsonObject().put("windows-x64",
            new JsonObject().put("sha256", "13".repeat(32)))))));
  }

  String digest(String code) {
    return "sha256:" + code.repeat(32);
  }

  String url(String version) {
    return "https://releases.example.com/weather/" + version + "/weather.jar";
  }

  private JsonObject version(String version, String notes, String digest) {
    return new JsonObject().put("version", version).put("notes", notes).put("targets", new JsonObject().put(
        "linux-x64", new JsonObject().put("sha256", digest.repeat(32))));
  }
}
