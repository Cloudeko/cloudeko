package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.HttpReadyCheck;
import dev.cloudeko.model.annotation.ReadyCheck;
import dev.cloudeko.model.annotation.ReadyTimeout;
import dev.cloudeko.model.annotation.SocketReadyCheck;
import dev.cloudeko.model.annotation.TcpReadyCheck;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Text;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(VertxExtension.class)
class ReadyCheckTest {

  private ReadyCheck ready(ProjectFiles files, String ready) throws IOException, TimeoutException {
    return files.read(files.getHeader() + "workloads:\n  web:\n    run: always\n    ready:\n" + ready)
        .getResources()
        .get(new ResourceAddress("workloads.web"))
        .getAnnotation(ReadyCheck.class);
  }

  private Resource workload(ProjectFiles files, String ready) throws IOException, TimeoutException {
    return files.read(files.getHeader() + "workloads:\n  web:\n    run: always\n    ready: " + ready + "\n")
        .getResources()
        .get(new ResourceAddress("workloads.web"));
  }

  private String failure(ProjectFiles files, String ready) {
    return files.readFailure(files.getHeader() + "workloads:\n  web:\n    run: always\n    ready: " + ready + "\n")
        .getMessage();
  }

  @Test
  void readsAnHttpReadyCheck(ProjectFiles files) throws IOException, TimeoutException {
    ReadyCheck ready = ready(files, "      http: http://127.0.0.1:8081/ready\n");

    assertThat(ready).isInstanceOfSatisfying(HttpReadyCheck.class, http -> assertThat(http.url())
        .isInstanceOfSatisfying(Literal.class, url -> assertThat(url.getValue()).isEqualTo(
            "http://127.0.0.1:8081/ready")));
  }

  @Test
  void readsATcpReadyCheck(ProjectFiles files) throws IOException, TimeoutException {
    ReadyCheck ready = ready(files, "      tcp: 127.0.0.1:5432\n");

    assertThat(ready).isInstanceOfSatisfying(TcpReadyCheck.class, tcp -> assertThat(tcp.address())
        .isInstanceOfSatisfying(Literal.class, address -> assertThat(address.getValue()).isEqualTo(
            "127.0.0.1:5432")));
  }

  @Test
  void readsASocketReadyCheck(ProjectFiles files) throws IOException, TimeoutException {
    ReadyCheck ready = ready(files, "      socket: \"${self.data}/state.sock\"\n");

    assertThat(ready).isInstanceOfSatisfying(SocketReadyCheck.class, socket -> assertThat(socket.path())
        .isInstanceOfSatisfying(Text.class, path -> assertThat(path).hasToString("${self.data}/state.sock")));
  }

  @Test
  void readsAVariableIntoAReadyCheck(ProjectFiles files) throws IOException, TimeoutException {
    ReadyCheck ready = files.read(files.getHeader() + """
        variables:
          port: {type: string}
        workloads:
          web:
            ready: {http: "http://127.0.0.1:${var.port}/ready"}
        """).getResources().get(new ResourceAddress("workloads.web")).getAnnotation(ReadyCheck.class);

    assertThat(ready).isInstanceOfSatisfying(HttpReadyCheck.class, http -> assertThat(http.url()).hasToString(
        "http://127.0.0.1:${var.port}/ready"));
  }

  @Test
  void failsOnTwoKindsOfReadyCheck(ProjectFiles files) {
    assertThat(failure(files, "{http: http://127.0.0.1/, tcp: 127.0.0.1:80}")).isEqualTo(files.at(15, 12)
        + "workloads.web.ready must have exactly one of http, tcp, or socket.");
  }

  @Test
  void failsOnAReadyCheckOfNoKind(ProjectFiles files) {
    assertThat(failure(files, "{}")).isEqualTo(files.at(15, 12) + "workloads.web.ready must have exactly one of http, "
        + "tcp, or socket.");
  }

  @ParameterizedTest
  @ValueSource(strings = { "exec", "grpc", "port", "path" })
  void failsOnAnUnknownKindOfReadyCheck(String kind, ProjectFiles files) {
    assertThat(failure(files, "{" + kind + ": a}")).isEqualTo(files.at(15, 15 + kind.length())
        + "workloads.web.ready has an unknown key " + kind + ": it must have exactly one of http, tcp, or socket, "
        + "and may have timeout.");
  }

  @Test
  void failsOnAReadyCheckThatIsNoMapping(ProjectFiles files) {
    assertThat(failure(files, "http://127.0.0.1/ready")).isEqualTo(files.at(15, 12)
        + "workloads.web.ready must be a mapping.");
  }

  @ParameterizedTest
  @ValueSource(strings = { "http", "tcp", "socket" })
  void failsOnAReadyCheckWhoseValueIsNoText(String kind, ProjectFiles files) {
    assertThat(failure(files, "{" + kind + ": [a]}")).isEqualTo(files.at(15, 15 + kind.length())
        + "workloads.web.ready." + kind + " must be text.");
  }

  @Test
  void readsTheTimeoutOfAReadyCheck(ProjectFiles files) throws IOException, TimeoutException {
    Resource web = workload(files, "{tcp: 127.0.0.1:5432, timeout: 2m}");

    assertThat(web.getAnnotation(ReadyCheck.class)).isInstanceOf(TcpReadyCheck.class);
    assertThat(web.getAnnotation(ReadyTimeout.class).duration()).isInstanceOfSatisfying(Literal.class,
        duration -> assertThat(duration.getValue()).isEqualTo("2m"));
  }

  @Test
  void readsATimeoutWrittenBeforeTheCheck(ProjectFiles files) throws IOException, TimeoutException {
    Resource web = workload(files, "{timeout: 500ms, socket: web.sock}");

    assertThat(web.getAnnotation(ReadyCheck.class)).isInstanceOf(SocketReadyCheck.class);
    assertThat(web.getAnnotation(ReadyTimeout.class).duration()).isInstanceOfSatisfying(Literal.class,
        duration -> assertThat(duration.getValue()).isEqualTo("500ms"));
  }

  @Test
  void leavesTheTimeoutOutWhenItIsNotWritten(ProjectFiles files) throws IOException, TimeoutException {
    Resource web = workload(files, "{http: http://127.0.0.1:8081/ready}");

    assertThat(web.getAnnotation(ReadyTimeout.class)).isNull();
  }

  @Test
  void failsOnATimeoutWithoutACheck(ProjectFiles files) {
    assertThat(failure(files, "{timeout: 30s}")).isEqualTo(files.at(15, 12)
        + "workloads.web.ready must have exactly one of http, tcp, or socket.");
  }

  @Test
  void failsOnATimeoutThatIsNoText(ProjectFiles files) {
    assertThat(failure(files, "{http: http://127.0.0.1/, timeout: [30s]}")).isEqualTo(files.at(15, 47)
        + "workloads.web.ready.timeout must be text.");
  }
}
