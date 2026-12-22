package dev.cloudeko.runtime.local.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.local.BuildSpecification;
import dev.cloudeko.runtime.local.BuildStatus;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class BuildCacheTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private BuildProject project;
  private BuildSpecification specification;

  @BeforeEach
  void createProject(Vertx vertx, @TempDir Path folder) throws IOException, InterruptedException {
    project = new BuildProject(vertx, folder, false).file(".gitignore", "out/\n")
        .file("app/src/Main.txt", "one")
        .git("init", "-q")
        .git("add", ".");
    specification = project.specification("mkdir -p out; cat src/Main.txt > out/main.txt; echo debug > out/debug.log")
        .setOutputs(List.of("out/*.txt"));
  }

  private List<String> applySixRuns() throws TimeoutException {
    List<String> keys = new ArrayList<>();
    for (int i = 1; i <= 6; i++) {
      keys.add(project.apply(specification, Map.of("command", "sha256:" + i)).getKey());
    }
    return keys;
  }

  private List<Path> listEntries() throws IOException {
    try (Stream<Path> paths = Files.list(project.getCacheFolder())) {
      return paths.filter(Files::isDirectory).toList();
    }
  }

  private void writeState(String environment, String type, String entry) throws IOException {
    Path state = project.getDataFolder().resolve("environments/" + environment + "/state.json");
    Files.createDirectories(state.getParent());
    Files.writeString(state, new JsonObject().put("resources", new JsonObject().put(type + ".web", new JsonObject()
        .put("type", type).put("attributes", new JsonObject().put("dir", entry)))).encode());
  }

  @Test
  void keepsTheOutputsOfARunAtTheirPathsInItsEntry() throws TimeoutException, IOException {
    BuildStatus status = project.apply(specification);

    Path entry = project.getRunFolder(status.getKey());
    assertThat(status.getDir()).isEqualTo(entry.toString());
    assertThat(entry.resolve("out/main.txt")).hasContent("one");
    assertThat(entry.resolve("out/debug.log")).doesNotExist();
    JsonObject record = new JsonObject(Files.readString(Path.of(entry + ".json")));
    assertThat(record.getString("build")).isEqualTo("builds.app");
    assertThat(record.getString("digest")).isEqualTo(status.getDigest());
    assertThat(record.getLong("time")).isPositive();
  }

  @Test
  void writesANewEntryForANewRunAndLeavesTheEarlierOne() throws TimeoutException, IOException {
    BuildStatus first = project.apply(specification);
    project.file("app/src/Main.txt", "two");

    BuildStatus second = project.apply(specification);

    assertThat(second.getDir()).isNotEqualTo(first.getDir());
    assertThat(Path.of(first.getDir()).resolve("out/main.txt")).hasContent("one");
    assertThat(Path.of(second.getDir()).resolve("out/main.txt")).hasContent("two");
  }

  @Test
  void keepsTheEntryOfThePriorRunWhenARebuildMakesTheSameContent() throws TimeoutException, IOException {
    BuildStatus first = project.apply(specification);
    project.file("app/src/Notes.txt", "not an output");

    BuildStatus second = project.getProvider().apply(new ApplyRequest<BuildSpecification, BuildStatus>().setAddress(
        BuildProject.APP).setSpecification(specification).setPrior(first).setKeyDigests(Map.of())).await(TIMEOUT)
        .getStatus();

    assertThat(project.countRuns()).isEqualTo(2);
    assertThat(second.getKey()).isNotEqualTo(first.getKey());
    assertThat(second.getDigest()).isEqualTo(first.getDigest());
    assertThat(second.getDir()).isEqualTo(first.getDir());
  }

  @Test
  void plansTheEntryOfThePriorRunForAKeptRunWithTheSameContent() throws TimeoutException, IOException {
    BuildStatus first = project.apply(specification);
    project.file("app/src/Notes.txt", "not an output");
    BuildStatus second = project.apply(specification);
    project.file("app/src/Notes.txt", "changed, and still not an output");
    project.apply(specification);
    project.file("app/src/Notes.txt", "not an output");

    PlanResponse<BuildStatus> plan = project.plan(specification, first);

    assertThat(plan.getStatus().getKey()).isEqualTo(second.getKey());
    assertThat(plan.getStatus().getDir()).isEqualTo(first.getDir());
  }

  @Test
  void usesTheEntryOfAKeptRunWithoutRunningItsCommand() throws TimeoutException, IOException {
    BuildStatus first = project.apply(specification);
    project.file("app/src/Main.txt", "two");
    project.apply(specification);
    project.file("app/src/Main.txt", "one");

    BuildStatus status = project.apply(specification);

    assertThat(project.countRuns()).isEqualTo(2);
    assertThat(Path.of(status.getDir()).resolve("out/main.txt")).hasContent("one");
    assertThat(status.toJson()).isEqualTo(first.toJson());
  }

  @Test
  void usesItsEntryWhenTheOutputsInTheProjectAreDeleted() throws TimeoutException, IOException {
    BuildStatus first = project.apply(specification);
    project.deleteFolder("app/out");

    BuildStatus status = project.apply(specification);

    assertThat(project.countRuns()).isOne();
    assertThat(Path.of(status.getDir()).resolve("out/main.txt")).hasContent("one");
    assertThat(status.getDigest()).isEqualTo(first.getDigest());
  }

  @Test
  void runsTheCommandAgainWhenItsEntryIsDeleted() throws TimeoutException, IOException {
    BuildStatus first = project.apply(specification);
    try (Stream<Path> paths = Files.walk(Path.of(first.getDir()))) {
      for (Path file : paths.sorted(Comparator.reverseOrder()).toList()) {
        Files.delete(file);
      }
    }

    BuildStatus status = project.apply(specification);

    assertThat(project.countRuns()).isEqualTo(2);
    assertThat(Path.of(status.getDir()).resolve("out/main.txt")).hasContent("one");
  }

  @Test
  void plansTheDigestOfAKeptRun() throws TimeoutException, IOException {
    BuildStatus first = project.apply(specification);
    project.file("app/src/Main.txt", "two");
    BuildStatus second = project.apply(specification);
    project.file("app/src/Main.txt", "one");

    PlanResponse<BuildStatus> plan = project.plan(specification, second);

    assertThat(plan.getAction()).isEqualTo(ChangeAction.UPDATE);
    assertThat(plan.getStatus().getKey()).isEqualTo(first.getKey());
    assertThat(plan.getStatus().getDir()).isEqualTo(first.getDir());
    assertThat(plan.getStatus().getDigest()).isEqualTo(first.getDigest());
  }

  @Test
  void keepsTheLastFiveRunsOfABuild() throws TimeoutException, IOException {
    List<String> keys = applySixRuns();

    assertThat(listEntries()).hasSize(5);
    assertThat(project.getRunFolder(keys.getFirst())).doesNotExist();
    assertThat(Path.of(project.getRunFolder(keys.getFirst()) + ".json")).doesNotExist();
    assertThat(keys.subList(1, 6)).allSatisfy(key -> assertThat(project.getRunFolder(key)).isDirectory());
  }

  @Test
  void keepsAnOlderEntryThatAWorkloadOfAnyEnvironmentUses() throws TimeoutException, IOException {
    String first = project.apply(specification, Map.of("command", "sha256:1")).getDir();
    writeState("staging", "workloads", first + "/out");

    applySixRuns();

    assertThat(Path.of(first)).isDirectory();
    assertThat(listEntries()).hasSize(6);
  }

  @Test
  void prunesAnOlderEntryThatOnlyAResourceOtherThanAWorkloadNames() throws TimeoutException, IOException {
    String first = project.apply(specification, Map.of("command", "sha256:1")).getDir();
    writeState("dev", "builds", first);

    applySixRuns();

    assertThat(Path.of(first)).doesNotExist();
    assertThat(listEntries()).hasSize(5);
  }

  @Test
  void runsTheCommandAgainForARunThatIsNoLongerKept() throws TimeoutException, IOException {
    applySixRuns();

    project.apply(specification, Map.of("command", "sha256:1"));

    assertThat(project.countRuns()).isEqualTo(7);
  }

  @Test
  void keepsTheRunsOfAnotherBuild() throws TimeoutException, IOException {
    BuildStatus other = project.getProvider().apply(new ApplyRequest<BuildSpecification, BuildStatus>().setAddress(
        new ResourceAddress("builds", "other")).setSpecification(specification).setKeyDigests(Map.of("command",
            "sha256:other")))
        .await(TIMEOUT).getStatus();

    applySixRuns();

    assertThat(project.getRunFolder(other.getKey())).isDirectory();
    assertThat(listEntries()).hasSize(6);
  }

  @Test
  void keepsNothingOfAFailedRun() {
    specification.setCommand(List.of("sh", "-c", "mkdir -p out; echo half > out/main.txt; exit 1"));

    Throwable failure = catchThrowable(() -> project.apply(specification));

    assertThat(failure).isNotNull();
    assertThat(project.getCacheFolder()).doesNotExist();
  }

  @Test
  void keepsNothingOfARunWithoutOutputs() {
    specification.setCommand(List.of("sh", "-c", "true"));

    Throwable failure = catchThrowable(() -> project.apply(specification));

    assertThat(failure).isNotNull();
    assertThat(project.getCacheFolder()).doesNotExist();
  }
}
