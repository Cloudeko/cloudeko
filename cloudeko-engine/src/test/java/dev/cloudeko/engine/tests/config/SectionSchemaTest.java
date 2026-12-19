package dev.cloudeko.engine.tests.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.ConfigException;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SectionSchemaTest extends ConfigTest {

  private Throwable validate(String resources) throws IOException, TimeoutException {
    Config config = read(HEADER + resources + "\n");
    return catchThrowable(() -> validator(config).validate(target("linux", "x64", "dev"), Map.of()).await(TIMEOUT));
  }

  @ParameterizedTest
  @ValueSource(strings = { "artifacts: {java: {path: jdk}}", "artifacts: {java: {url: https://a/jdk.tar.gz}}",
      "artifacts: {java: {url: http://a/jdk.zip, strip: 0}}",
      "builds: {jar: {dir: w, command: [mvn], watch: [src], output: w/a.jar}}",
      "files: {routes: {name: routes.yaml, content: a}}",
      "files: {routes: {name: .routes, content: a}}", "files: {routes: {name: a..b, content: \"\"}}",
      "secrets: {password: {}}", "secrets: {password: {description: the password}}",
      "workloads: {web: {run: always, command: [web], ports: [http]}}",
      "workloads: {web: {run: always, command: [web], ports: [{name: http, port: 8080}], stop: 10s}}",
      "workloads: {web: {run: always, command: [web], ready: {socket: a.sock}}}",
      "workloads: {web: {run: always, command: [web], ports: [http], ready: {http: /health, port: http}}}",
      "workloads: {web: {run: always, command: [web], ready: {tcp: http}, dir: w, env: {A: b}}}",
      "workloads: {web: {run: once, command: [web], stop: 500ms}}",
      "workloads: {migrate: {run: once, command: [migrate], wait_for: [workloads.web]}, web: {run: always, command: "
          + "[web], ports: [http]}}" })
  void acceptsTheKeysOfEachSection(String resources) throws IOException, TimeoutException {
    assertThat(validate(resources)).isNull();
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      artifacts: {java: {}}                                          | 19 | artifacts.java: Instance does not have required property "path".
      artifacts: {java: {path: jdk, url: https://a/jdk.tar.gz}}      | 19 | artifacts.java: Instance does not match exactly one subschema (2 matches).
      artifacts: {java: {url: ftp://a/jdk.tar.gz}}                   | 25 | artifacts.java.url: String does not match pattern.
      artifacts: {java: {path: jdk, strip: -1}}                      | 38 | artifacts.java.strip: -1 is less than 0.
      artifacts: {java: {path: jdk, unpack: false}}                  | 39 | artifacts.java.unpack: Property "unpack" does not match additional properties schema.
      artifacts: {java: {path: jdk, mirror: a}}                      | 39 | artifacts.java.mirror: Property "mirror" does not match additional properties schema.
      builds: {jar: {dir: w, command: [mvn], watch: [src]}}          | 15 | builds.jar: Instance does not have required property "output".
      files: {routes: {}}                                            | 17 | files.routes: Instance does not have required property "name".
      files: {routes: {name: a.yaml}}                                | 17 | files.routes: Instance does not have required property "content".
      files: {routes: {name: a.yaml, content: [a]}}                  | 41 | files.routes.content: Instance type array is invalid. Expected string.
      files: {routes: {name: a/b.yaml, content: a}}                  | 24 | files.routes.name: String does not match pattern.
      files: {routes: {name: 'a\\b.yaml', content: a}}             | 24 | files.routes.name: String does not match pattern.
      files: {routes: {name: "", content: a}}                        | 24 | files.routes.name: String does not match pattern.
      files: {routes: {name: .., content: a}}                        | 24 | files.routes.name: Instance matched "not" schema.
      files: {routes: {name: ., content: a}}                         | 24 | files.routes.name: Instance matched "not" schema.
      secrets: {password: {value: hunter2}}                          | 29 | secrets.password.value: Property "value" does not match additional properties schema.
      workloads: {web: {command: [web], ports: [http]}}              | 18 | workloads.web: Instance does not have required property "run".
      workloads: {web: {run: sometimes, command: [web]}}             | 24 | workloads.web.run: Instance does not match any of ["always","once"].
      workloads: {web: {run: always, command: [], ports: [http]}}    | 41 | workloads.web.command: Array has too few items (0 < 1).
      workloads: {web: {run: always, command: [web]}}                | 18 | workloads.web: Instance does not have required property "ready".
      workloads: {web: {run: once, command: [web], ports: [http]}}   | 53 | workloads.web.ports: Property "ports" does not match schema.
      workloads: {web: {run: once, command: [web], ready: {tcp: a}}} | 53 | workloads.web.ready: Property "ready" does not match schema.
      workloads: {web: {run: always, command: [web], ports: [1http]}} | 56 | workloads.web.ports[0]: String does not match pattern.
      workloads: {web: {run: always, command: [web], ports: [{name: http, port: 70000}]}} | 75 | workloads.web.ports[0].port: 70000 is greater than 65535.
      workloads: {web: {run: always, command: [web], ready: {tcp: a, socket: b}}} | 72 | workloads.web.ready.socket: Property "socket" does not match additional properties schema.
      workloads: {web: {run: always, command: [web], ports: [http], stop: soon}} | 69 | workloads.web.stop: String does not match pattern.
      workloads: {web: {run: always, command: [web], ports: [http], env: {A: [b]}}} | 72 | workloads.web.env.A: Instance type array is invalid. Expected string.
      workloads: {web: {run: always, command: [web], ports: [http], wait_for: [files.routes]}} | 74 | workloads.web.wait_for[0]: String does not match pattern.
      """)
  void failsOnKeysThatTheSchemaOfTheirSectionRejects(String resources, int column, String message)
      throws IOException, TimeoutException {
    assertThat(validate(resources)).isInstanceOf(ConfigException.class).hasMessage(at(12, column) + message);
  }
}
