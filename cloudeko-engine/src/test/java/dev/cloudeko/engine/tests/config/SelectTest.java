package dev.cloudeko.engine.tests.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.Location;
import dev.cloudeko.engine.config.internal.Node;
import dev.cloudeko.engine.config.internal.Resource;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.io.IOException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

class SelectTest extends ConfigTest {

  private Resource java(String url) throws IOException, TimeoutException {
    Config config = read(HEADER + "artifacts:\n  java:\n    url:\n" + url.indent(6));
    return config.resourcesByAddress().get("artifacts.java");
  }

  private String url(Resource resource, Target target) {
    return resource.resolve(target).getString("url");
  }

  @Test
  void choosesTheEntryThatMatchesTheTarget() throws IOException, TimeoutException {
    Resource java = java("""
        select:
          - when: {os: linux}
            value: linux.tar.gz
          - when: {os: windows}
            value: windows.zip
        """);

    assertThat(url(java, target("linux", "x64", "dev"))).isEqualTo("linux.tar.gz");
    assertThat(url(java, target("windows", "x64", "dev"))).isEqualTo("windows.zip");
  }

  @Test
  void choosesTheDefaultWhenNoEntryMatches() throws IOException, TimeoutException {
    Resource java = java("""
        select:
          - when: {os: linux}
            value: linux.tar.gz
          - default: other.zip
        """);

    assertThat(url(java, target("windows", "arm64", "dev"))).isEqualTo("other.zip");
  }

  @Test
  void prefersAMatchingEntryToTheDefault() throws IOException, TimeoutException {
    Resource java = java("""
        select:
          - default: other.zip
          - when: {arch: [x64, arm64]}
            value: any.tar.gz
        """);

    assertThat(url(java, target("windows", "arm64", "dev"))).isEqualTo("any.tar.gz");
  }

  @Test
  void failsWhenNoEntryMatchesAndThereIsNoDefault() throws IOException, TimeoutException {
    Resource java = java("""
        select:
          - when: {os: linux}
            value: linux.tar.gz
        """);

    assertThat(catchThrowable(() -> java.resolve(target("windows", "x64", "production")))).isInstanceOf(
        ConfigException.class).hasMessage(
            at(15, 7) + "artifacts.java.url has no entry for the target {os=windows, "
                + "arch=x64, env=production}, and no default.");
  }

  @Test
  void choosesTheMostSpecificEntry() throws IOException, TimeoutException {
    Resource java = java("""
        select:
          - when: {os: linux}
            value: linux.tar.gz
          - when: {os: linux, arch: arm64}
            value: linux-arm64.tar.gz
          - when: {os: linux, arch: arm64, env: dev}
            value: linux-arm64-dev.tar.gz
        """);

    assertThat(url(java, target("linux", "x64", "dev"))).isEqualTo("linux.tar.gz");
    assertThat(url(java, target("linux", "arm64", "production"))).isEqualTo("linux-arm64.tar.gz");
    assertThat(url(java, target("linux", "arm64", "dev"))).isEqualTo("linux-arm64-dev.tar.gz");
  }

  @Test
  void failsWhenTwoEntriesMatchAndNeitherIsMoreSpecific() throws IOException, TimeoutException {
    Resource java = java("""
        select:
          - when: {os: linux}
            value: linux.tar.gz
          - when: {arch: x64}
            value: x64.tar.gz
          - default: other.zip
        """);

    assertThat(url(java, target("linux", "arm64", "dev"))).isEqualTo("linux.tar.gz");
    assertThat(catchThrowable(() -> java.resolve(target("linux", "x64", "dev")))).isInstanceOf(ConfigException.class)
        .hasMessage(at(15, 7) + "artifacts.java.url has two entries for the target {os=linux, arch=x64, env=dev}, "
            + "at lines 16 and 18, and neither is more specific.");
  }

  @Test
  void failsWhenTwoEntriesNameTheSameLabels() throws IOException, TimeoutException {
    Resource java = java("""
        select:
          - when: {os: [linux, windows]}
            value: any.tar.gz
          - when: {os: linux}
            value: linux.tar.gz
        """);

    assertThat(catchThrowable(() -> java.resolve(target("linux", "x64", "dev")))).hasMessageEndingWith(
        "at lines 16 and 18, and neither is more specific.");
  }

  @Test
  void failsWhenTheMostSpecificEntriesTie() throws IOException, TimeoutException {
    Resource java = java("""
        select:
          - when: {os: linux}
            value: linux.tar.gz
          - when: {os: linux, arch: x64}
            value: linux-x64.tar.gz
          - when: {os: linux, env: dev}
            value: linux-dev.tar.gz
        """);

    assertThat(url(java, target("linux", "x64", "production"))).isEqualTo("linux-x64.tar.gz");
    assertThat(catchThrowable(() -> java.resolve(target("linux", "x64", "dev")))).hasMessageEndingWith(
        "at lines 18 and 20, and neither is more specific.");
  }

  @Test
  void choosesByEnvironment() throws IOException, TimeoutException {
    Resource java = java("""
        select:
          - when: {env: dev}
            value: debug.tar.gz
          - when: {env: production}
            value: release.tar.gz
        """);

    assertThat(url(java, target("linux", "x64", "dev"))).isEqualTo("debug.tar.gz");
    assertThat(url(java, target("linux", "x64", "production"))).isEqualTo("release.tar.gz");
  }

  @Test
  void resolvesASelectInAListAndNamesItsIndex() throws IOException, TimeoutException {
    Config config = read(HEADER + """
        workloads:
          web:
            command: [run, {select: [{when: {os: linux}, value: web}]}]
        """);
    Resource web = config.resourcesByAddress().get("workloads.web");

    assertThat(web.resolve(target("linux", "x64", "dev")).getJsonArray("command")).isEqualTo(new JsonArray().add("run")
        .add("web"));
    assertThat(catchThrowable(() -> web.resolve(target("windows", "x64", "dev")))).hasMessage(at(14, 20)
        + "workloads.web.command[1] has no entry for the target {os=windows, arch=x64, env=dev}, and no default.");
  }

  @Test
  void resolvesASelectInsideTheValueOfAnother() throws IOException, TimeoutException {
    Resource java = java("""
        select:
          - when: {os: linux}
            value:
              select:
                - when: {arch: arm64}
                  value: linux-arm64.tar.gz
                - default: linux.tar.gz
          - default: other.zip
        """);

    assertThat(url(java, target("linux", "arm64", "dev"))).isEqualTo("linux-arm64.tar.gz");
    assertThat(url(java, target("linux", "x64", "dev"))).isEqualTo("linux.tar.gz");
    assertThat(url(java, target("windows", "x64", "dev"))).isEqualTo("other.zip");
  }

  @Test
  void resolvesAMappingAsTheValueOfAnEntry() throws IOException, TimeoutException {
    Config config = read(HEADER + """
        workloads:
          web:
            env:
              select:
                - when: {env: dev}
                  value: {DEBUG: "1"}
                - default: {}
        """);
    Resource web = config.resourcesByAddress().get("workloads.web");

    assertThat(web.resolve(target("linux", "x64", "dev")).getJsonObject("env")).isEqualTo(new JsonObject().put("DEBUG",
        "1"));
    assertThat(web.resolve(target("linux", "x64", "production")).getJsonObject("env")).isEqualTo(new JsonObject());
  }

  @Test
  void turnsValuesWithoutASelectIntoJson() throws IOException, TimeoutException {
    Config config = read(HEADER + "workloads:\n  web: {run: always, ports: [http, {name: web, port: 8080}]}\n");
    Resource web = config.resourcesByAddress().get("workloads.web");

    assertThat(web.resolve(target("linux", "x64", "dev"))).isEqualTo(new JsonObject().put("run", "always").put("ports",
        new JsonArray().add("http").add(new JsonObject().put("name", "web").put("port", 8080))));
    assertThat(web.keys().resolve(target("linux", "x64", "dev"), web.address())).isEqualTo(web.keys());
  }

  @Test
  void keepsTheLocationOfTheChosenValue() throws IOException, TimeoutException {
    Resource java = java("""
        select:
          - when: {os: linux}
            value: linux.tar.gz
        """);

    assertThat(java.keys().resolve(target("linux", "x64", "dev"), java.address()).asMapping("keys").entries().get(
        "url")).isInstanceOf(Node.Scalar.class).extracting(Node::location).isEqualTo(new Location(file, 17, 18));
  }

  @Test
  void isCompatibleWithEveryTargetWithoutCompatibleWith() throws IOException, TimeoutException {
    Config config = read(HEADER + "workloads:\n  web: {run: always}\n");

    assertThat(config.resourcesByAddress().get("workloads.web").isCompatible(target("windows", "arm64",
        "production"))).isTrue();
  }

  @Test
  void isCompatibleOnlyWithTheTargetsItsCompatibleWithMatches() throws IOException, TimeoutException {
    Config config = read(HEADER + "workloads:\n  web: {run: always, compatible_with: {os: linux, env: [dev]}}\n");
    Resource web = config.resourcesByAddress().get("workloads.web");

    assertThat(web.isCompatible(target("linux", "arm64", "dev"))).isTrue();
    assertThat(web.isCompatible(target("linux", "x64", "production"))).isFalse();
    assertThat(web.isCompatible(target("windows", "x64", "dev"))).isFalse();
  }
}
