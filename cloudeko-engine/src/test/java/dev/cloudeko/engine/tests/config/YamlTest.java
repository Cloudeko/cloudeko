package dev.cloudeko.engine.tests.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.Location;
import dev.cloudeko.engine.config.internal.Node;
import dev.cloudeko.engine.config.internal.Select;
import io.vertx.core.file.FileSystemException;
import io.vertx.core.json.JsonObject;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class YamlTest extends ConfigTest {

  private Node.Mapping keys(Config config, String address) {
    return config.resourcesByAddress().get(address).keys().asMapping(address);
  }

  @Test
  void keepsTheLineAndColumnOfEveryValue() throws IOException, TimeoutException {
    Config config = read(HEADER + """
        workloads:
          web:
            command: [run, --port, "8080"]
            env:
              NAME: value
        """);

    Node.Mapping keys = keys(config, "workloads.web");
    Node.Sequence command = keys.entries().get("command").asSequence("command");
    Node.Mapping env = keys.entries().get("env").asMapping("env");
    assertThat(keys.location()).isEqualTo(new Location(file, 14, 5));
    assertThat(command.location()).isEqualTo(new Location(file, 14, 14));
    assertThat(command.items()).extracting(Node::location).containsExactly(new Location(file, 14, 15),
        new Location(file, 14, 20), new Location(file, 14, 28));
    assertThat(env.location()).isEqualTo(new Location(file, 16, 7));
    assertThat(env.entries().get("NAME")).isEqualTo(new Node.Scalar("value", "value", new Location(file, 16, 13)));
  }

  @Test
  void keepsTheLinesOfABlockOfText() throws IOException, TimeoutException {
    Config config = read(HEADER + """
        files:
          routes:
            content: |
              first
              second
        """);

    assertThat(keys(config, "files.routes").entries().get("content")).isEqualTo(new Node.Scalar("first\nsecond\n",
        "first\nsecond\n", new Location(file, 14, 14)));
  }

  @Test
  void readsPlainNumbersAndBooleansAsYamlDoesAndKeepsTheirText() throws IOException, TimeoutException {
    Config config = read(HEADER + """
        artifacts:
          java: {strip: 1, enabled: false, ratio: 0.5, quoted: "2", version: 1.0.0}
        """);

    assertThat(keys(config, "artifacts.java").entries().values()).extracting(value -> value.asText("value"))
        .containsExactly("1", "false", "0.5", "2", "1.0.0");
    assertThat(keys(config, "artifacts.java").toJson()).isEqualTo(new JsonObject().put("strip", 1).put("enabled",
        false).put("ratio", 0.5).put("quoted", "2").put("version", "1.0.0"));
  }

  @Test
  void keepsQuotedNullAndEmptyTextAsText() throws IOException, TimeoutException {
    Config config = read(HEADER + """
        artifacts:
          java: {first: "null", second: ""}
        """);

    assertThat(keys(config, "artifacts.java").entries().values()).extracting(value -> value.asText("value"))
        .containsExactly("null", "");
  }

  @ParameterizedTest
  @ValueSource(strings = { "~", "null", "" })
  void failsOnAMissingValue(String value) {
    assertThat(readFailure(HEADER + "artifacts:\n  java:\n    strip: " + value + "\n")).hasMessageStartingWith(
        file + ":14:").hasMessageEndingWith(": a value is missing.");
  }

  @Test
  void failsOnAKeyWrittenTwice() {
    assertThat(readFailure(HEADER + """
        artifacts:
          java:
            strip: 1
            strip: 2
        """)).hasMessage(at(15, 5) + "the key strip appears twice.");
  }

  @Test
  void failsOnAKeyThatIsNotText() {
    assertThat(readFailure(HEADER + """
        artifacts:
          java:
            ? [a, b]
            : c
        """)).hasMessage(at(14, 7) + "a key must be text.");
  }

  @Test
  void failsOnYamlThatDoesNotParseAndSaysWhere() {
    assertThat(readFailure(HEADER + """
        workloads:
          web:
            command: [run
        """)).hasMessageStartingWith(file + ":15:").hasMessageContaining("expected ',' or ']'");
  }

  @Test
  void keepsTheValuesOfYamlThatDoesNotParseOutOfItsMessage() {
    assertThat(readFailure(HEADER + """
        workloads:
          web:
            env: {TOKEN: 'hunter2
        """)).hasMessageStartingWith(file + ":").hasMessageNotContaining("hunter2");
  }

  @Test
  void failsOnTwoDocuments() {
    assertThat(readFailure(HEADER + "---\nname: second\n"))
        .hasMessage(at(12, 1) + "expected a single document in the stream, but found another document.");
  }

  @ParameterizedTest
  @ValueSource(strings = { "", "# nothing yet\n" })
  void failsOnAnEmptyFile(String content) {
    assertThat(readFailure(content)).hasMessage(at(1, 1) + "cloudeko.yaml is empty.");
  }

  @Test
  void failsOnAFileThatIsNotAMapping() {
    assertThat(readFailure("- name\n")).hasMessage(at(1, 1) + "cloudeko.yaml must be a mapping.");
  }

  @Test
  void failsAsTheFileSystemDoesOnAMissingFile() {
    assertThat(catchThrowable(() -> reader.read(folder.resolve("missing.yaml").toString()).await(TIMEOUT))).isInstanceOf(
        FileSystemException.class);
  }

  @Test
  void readsASelectWithItsEntriesAndDefault() throws IOException, TimeoutException {
    Config config = read(HEADER + """
        artifacts:
          java:
            url:
              select:
                - when: {os: linux}
                  value: linux.tar.gz
                - when: {os: windows, arch: [x64, arm64]}
                  value: windows.zip
                - default: other.tar.gz
        """);

    Select select = (Select) keys(config, "artifacts.java").entries().get("url");
    assertThat(select.location()).isEqualTo(new Location(file, 15, 7));
    assertThat(select.entries()).extracting(entry -> entry.when().valuesByLabel()).containsExactly(Map.of("os",
        Set.of("linux")),
        Map.of("os", Set.of("windows"), "arch", Set.of("x64",
            "arm64")));
    assertThat(select.entries()).extracting(entry -> entry.value().asText("value")).containsExactly("linux.tar.gz",
        "windows.zip");
    assertThat(select.entries().getFirst().when().location()).isEqualTo(new Location(file, 16, 17));
    assertThat(select.fallback().asText("default")).isEqualTo("other.tar.gz");
  }

  @Test
  void readsASelectWithoutADefault() throws IOException, TimeoutException {
    Config config = read(HEADER + """
        artifacts:
          java:
            url: {select: [{when: {os: linux}, value: linux.tar.gz}]}
        """);

    assertThat(((Select) keys(config, "artifacts.java").entries().get("url")).fallback()).isNull();
  }

  @Test
  void readsASelectInAList() throws IOException, TimeoutException {
    Config config = read(HEADER + """
        workloads:
          web:
            command: [run, {select: [{when: {os: linux}, value: a}, {default: b}]}]
        """);

    assertThat(keys(config, "workloads.web").entries().get("command").asSequence("command").items().get(1))
        .isInstanceOf(Select.class);
  }

  @Test
  void failsOnASelectBesideOtherKeys() {
    assertThat(readFailure(HEADER + """
        artifacts:
          java:
            url: {select: [{default: a}], other: b}
        """)).hasMessage(at(14, 10) + "select must be the only key of its mapping.");
  }

  @Test
  void failsOnASelectThatIsNotAList() {
    assertThat(readFailure(HEADER + """
        artifacts:
          java:
            url: {select: a}
        """)).hasMessage(at(14, 19) + "select must be a list.");
  }

  @Test
  void failsOnASelectWithNoEntries() {
    assertThat(readFailure(HEADER + """
        artifacts:
          java:
            url: {select: []}
        """)).hasMessage(at(14, 10) + "select has no entries.");
  }

  @Test
  void failsOnAnEntryThatIsNotAMapping() {
    assertThat(readFailure(HEADER + """
        artifacts:
          java:
            url: {select: [a]}
        """)).hasMessage(at(14, 20) + "an entry of select must be a mapping.");
  }

  @Test
  void failsOnAnEntryWithAnUnknownKey() {
    assertThat(readFailure(HEADER + """
        artifacts:
          java:
            url: {select: [{when: {os: linux}, value: a, then: b}]}
        """)).hasMessage(at(14, 56) + "an entry of select has an unknown key then.");
  }

  @Test
  void failsOnAnEntryWithoutWhen() {
    assertThat(readFailure(HEADER + """
        artifacts:
          java:
            url: {select: [{value: a}]}
        """)).hasMessage(at(14, 20) + "an entry of select has no when.");
  }

  @Test
  void failsOnAnEntryWithoutValue() {
    assertThat(readFailure(HEADER + """
        artifacts:
          java:
            url: {select: [{when: {os: linux}}]}
        """)).hasMessage(at(14, 20) + "an entry of select has no value.");
  }

  @Test
  void failsOnASecondDefault() {
    assertThat(readFailure(HEADER + """
        artifacts:
          java:
            url: {select: [{default: a}, {default: b}]}
        """)).hasMessage(at(14, 34) + "select has a second default.");
  }

  @Test
  void failsOnADefaultWithAnotherKey() {
    assertThat(readFailure(HEADER + """
        artifacts:
          java:
            url: {select: [{default: a, value: b}]}
        """)).hasMessage(at(14, 40) + "the default entry of select has an unknown key value.");
  }

  @Test
  void failsOnAWhenThatIsNotAMapping() {
    assertThat(readFailure(HEADER + """
        artifacts:
          java:
            url: {select: [{when: linux, value: a}]}
        """)).hasMessage(at(14, 27) + "when must be a mapping.");
  }

  @Test
  void failsOnAWhenThatNamesNoLabel() {
    assertThat(readFailure(HEADER + """
        artifacts:
          java:
            url: {select: [{when: {}, value: a}]}
        """)).hasMessage(at(14, 27) + "a selector names no label.");
  }

  @Test
  void failsOnALabelWithNoValueToMatch() {
    assertThat(readFailure(HEADER + """
        artifacts:
          java:
            url: {select: [{when: {os: []}, value: a}]}
        """)).hasMessage(at(14, 32) + "the label os has no value to match.");
  }

  @Test
  void failsOnALabelValueThatIsNotText() {
    assertThat(readFailure(HEADER + """
        artifacts:
          java:
            url: {select: [{when: {os: {name: linux}}, value: a}]}
        """)).hasMessage(at(14, 32) + "a value of the label os must be text.");
  }

  @Test
  void readsTheValuesOfAnEnvironmentWithTheirLocations() throws IOException, TimeoutException {
    Map<String, Node> values = readValues("""
        units: metric
        memory: {select: [{when: {os: linux}, value: 512m}, {default: 1g}]}
        """);

    assertThat(values.keySet()).containsExactly("units", "memory");
    assertThat(values.get("units")).isEqualTo(new Node.Scalar("metric", "metric", new Location(valuesFile, 1, 8)));
    assertThat(values.get("memory")).isInstanceOf(Select.class);
  }

  @Test
  void readsAnEmptyMappingOfValues() throws IOException, TimeoutException {
    assertThat(readValues("{}\n")).isEmpty();
  }

  @Test
  void failsOnValuesThatAreNotAMapping() {
    assertThat(catchThrowable(() -> readValues("- metric\n"))).hasMessage(valuesFile
        + ":1:1: production.vars.yaml must be a mapping.");
  }

  @Test
  void failsOnAnEmptyValuesFile() {
    assertThat(catchThrowable(() -> readValues(""))).hasMessage(valuesFile + ":1:1: production.vars.yaml is empty.");
  }

  @Test
  void failsAsTheFileSystemDoesOnAMissingValuesFile() {
    assertThat(catchThrowable(() -> reader.readValues(folder.resolve("missing.vars.yaml").toString()).await(TIMEOUT)))
        .isInstanceOf(FileSystemException.class);
  }

  @Test
  void readsEveryItemOfAList() throws IOException, TimeoutException {
    Config config = read(HEADER + """
        builds:
          jar:
            watch:
              - src/**
              - pom.xml
        """);

    assertThat(keys(config, "builds.jar").entries().get("watch").asSequence("watch").items()).extracting(
        item -> item.asText("item")).isEqualTo(List.of("src/**", "pom.xml"));
  }
}
