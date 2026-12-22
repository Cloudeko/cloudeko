package dev.cloudeko.runtime.local.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.runtime.DeleteRequest;
import dev.cloudeko.runtime.local.BuildSpecification;
import dev.cloudeko.runtime.local.BuildStatus;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class BuildDeleteTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private BuildProject project;
  private BuildSpecification specification;

  @BeforeEach
  void createProject(Vertx vertx, @TempDir Path folder) throws IOException {
    project = new BuildProject(vertx, folder, false).file("app/src/Main.txt", "one");
    specification = project.specification("mkdir -p out; cat src/Main.txt > out/main.txt").setInputs(List.of(
        "src/**"));
  }

  private void delete(ResourceAddress address, BuildStatus prior, boolean isDestroyed) throws TimeoutException {
    project.getProvider().delete(new DeleteRequest<BuildStatus>().setAddress(address).setPrior(prior).setDestroyed(
        isDestroyed)).await(TIMEOUT);
  }

  private Path keepRunOfAnotherBuild() throws IOException {
    Path run = Files.createDirectories(project.getCacheFolder().resolve("other"));
    Files.writeString(Path.of(run + ".json"), "{\"build\":\"builds.other\",\"time\":1,\"digest\":\"\"}");
    return run;
  }

  @Test
  void keepsItsOutputsItsCacheAndItsLogWhenItIsNotDestroyed() throws TimeoutException, IOException {
    BuildStatus prior = project.apply(specification);

    delete(BuildProject.APP, prior, false);

    assertThat(project.read("app/out/main.txt")).isEqualTo("one");
    assertThat(Path.of(prior.getDir()).resolve("out/main.txt")).hasContent("one");
    assertThat(project.getEnvironmentFolder().resolve("builds/app.log")).exists();
  }

  @Test
  void deletesItsCacheAndItsLogWhenItIsDestroyed() throws TimeoutException {
    BuildStatus prior = project.apply(specification);

    delete(BuildProject.APP, prior, true);

    assertThat(project.getRunFolder(prior.getKey())).doesNotExist();
    assertThat(project.getEnvironmentFolder().resolve("builds")).doesNotExist();
    assertThat(project.getDataFolder().resolve("cache")).doesNotExist();
  }

  @Test
  void deletesEveryRunItKeptWhenItIsDestroyed() throws TimeoutException, IOException {
    BuildStatus first = project.apply(specification);
    project.file("app/src/Main.txt", "two");
    BuildStatus second = project.apply(specification);

    delete(BuildProject.APP, second, true);

    assertThat(first.getKey()).isNotEqualTo(second.getKey());
    assertThat(project.getRunFolder(first.getKey())).doesNotExist();
    assertThat(project.getRunFolder(second.getKey())).doesNotExist();
  }

  @Test
  void keepsItsOutputsInTheProjectWhenItIsDestroyed() throws TimeoutException, IOException {
    BuildStatus prior = project.apply(specification);

    delete(BuildProject.APP, prior, true);

    assertThat(project.read("app/out/main.txt")).isEqualTo("one");
  }

  @Test
  void keepsTheRunsAndTheLogsOfAnotherBuild() throws TimeoutException, IOException {
    BuildStatus prior = project.apply(specification);
    Path other = keepRunOfAnotherBuild();
    Path log = Files.writeString(project.getEnvironmentFolder().resolve("builds/other.log"), "other");

    delete(BuildProject.APP, prior, true);

    assertThat(Path.of(other + ".json")).exists();
    assertThat(log).hasContent("other");
    assertThat(project.getEnvironmentFolder().resolve("builds/app.log")).doesNotExist();
    assertThat(project.getRunFolder(prior.getKey())).doesNotExist();
  }

  @Test
  void destroysABuildThatNeverRan() throws TimeoutException {
    delete(BuildProject.APP, new BuildStatus(), true);

    assertThat(project.getDataFolder()).doesNotExist();
  }

  @Test
  void destroysABuildTwice() throws TimeoutException {
    BuildStatus prior = project.apply(specification);
    delete(BuildProject.APP, prior, true);

    delete(BuildProject.APP, prior, true);

    assertThat(project.getDataFolder().resolve("cache")).doesNotExist();
  }
}
