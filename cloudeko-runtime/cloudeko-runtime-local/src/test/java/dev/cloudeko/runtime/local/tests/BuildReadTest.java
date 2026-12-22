package dev.cloudeko.runtime.local.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.runtime.ReadRequest;
import dev.cloudeko.runtime.ReadResponse;
import dev.cloudeko.runtime.local.BuildSpecification;
import dev.cloudeko.runtime.local.BuildStatus;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class BuildReadTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private BuildProject project;
  private BuildSpecification specification;

  @BeforeEach
  void createProject(Vertx vertx, @TempDir Path folder) throws IOException {
    project = new BuildProject(vertx, folder, false).file("app/src/Main.txt", "one");
    specification = project.specification("mkdir -p out; cat src/Main.txt > out/main.txt").setInputs(List.of(
        "src/**"));
  }

  private BuildStatus read(BuildStatus prior) throws TimeoutException {
    return project.getProvider().read(new ReadRequest<BuildStatus>().setAddress(BuildProject.APP).setPrior(prior))
        .map(ReadResponse::getStatus)
        .await(TIMEOUT);
  }

  @Test
  void readsItsStatusWhileItsFolderExists() throws TimeoutException {
    BuildStatus prior = project.apply(specification);

    assertThat(read(prior).toJson()).isEqualTo(prior.toJson());
  }

  @Test
  void readsItsStatusWhileAnOutputIsMissing() throws TimeoutException, IOException {
    BuildStatus prior = project.apply(specification);
    project.deleteFolder("app/out");

    assertThat(read(prior).toJson()).isEqualTo(prior.toJson());
  }

  @Test
  void readsItsStatusWhileItsFolderInTheProjectIsGone() throws TimeoutException, IOException {
    BuildStatus prior = project.apply(specification);
    project.deleteFolder("app");

    assertThat(read(prior).toJson()).isEqualTo(prior.toJson());
  }

  @Test
  void readsNothingWhenItsEntryIsGone() throws TimeoutException, IOException {
    BuildStatus prior = project.apply(specification);
    project.deleteFolder("../data/cache/builds/" + Path.of(prior.getDir()).getFileName());

    assertThat(read(prior)).isNull();
  }
}
