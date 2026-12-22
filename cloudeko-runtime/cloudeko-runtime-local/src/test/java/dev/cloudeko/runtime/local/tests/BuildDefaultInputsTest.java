package dev.cloudeko.runtime.local.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.local.BuildSpecification;
import dev.cloudeko.runtime.local.BuildStatus;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class BuildDefaultInputsTest {

  private BuildProject project;
  private BuildSpecification specification;

  @BeforeEach
  void createProject(Vertx vertx, @TempDir Path folder) throws IOException, InterruptedException {
    project = new BuildProject(vertx, folder, false).file(".gitignore", "out/\ngenerated/\n")
        .file("app/src/Main.txt", "one")
        .file("app/README.md", "readme")
        .file("app/generated/cache.txt", "cache")
        .file("other/Other.txt", "other")
        .git("init", "-q")
        .git("add", ".");
    specification = project.specification("mkdir -p out; cat src/Main.txt > out/main.txt");
  }

  @Test
  void plansNoChangeWhileNoInputChanges() throws TimeoutException {
    BuildStatus prior = project.apply(specification);

    PlanResponse<BuildStatus> plan = project.plan(specification, prior);

    assertThat(plan.getAction()).isNull();
    assertThat(plan.getStatus().toJson()).isEqualTo(prior.toJson());
  }

  @Test
  void readsAFileThatGitTracks() throws TimeoutException, IOException {
    BuildStatus prior = project.apply(specification);
    project.file("app/src/Main.txt", "two");

    PlanResponse<BuildStatus> plan = project.plan(specification, prior);

    assertThat(plan.getAction()).isEqualTo(ChangeAction.UPDATE);
    assertThat(plan.getStatus().getKey()).isNotEqualTo(prior.getKey());
  }

  @Test
  void readsANewFileThatGitDoesNotTrackYet() throws TimeoutException, IOException {
    BuildStatus prior = project.apply(specification);
    project.file("app/src/deep/Other.txt", "new");

    assertThat(project.plan(specification, prior).getAction()).isEqualTo(ChangeAction.UPDATE);
  }

  @Test
  void skipsAFileThatGitIgnores() throws TimeoutException, IOException {
    BuildStatus prior = project.apply(specification);
    project.file("app/generated/cache.txt", "changed cache");
    project.file("app/generated/more.txt", "more");

    assertThat(project.plan(specification, prior).getAction()).isNull();
  }

  @Test
  void skipsItsOutputsWhenGitIgnoresThem() throws TimeoutException, IOException {
    BuildStatus prior = project.apply(specification);
    project.file("app/out/main.txt", "edited by hand");

    assertThat(project.plan(specification, prior).getAction()).isNull();
  }

  @Test
  void skipsAFileOutsideItsFolder() throws TimeoutException, IOException {
    BuildStatus prior = project.apply(specification);
    project.file("other/Other.txt", "changed");
    project.file("app.txt", "beside the folder");

    assertThat(project.plan(specification, prior).getAction()).isNull();
  }

  @Test
  void skipsAFileThatGitTracksButIsDeleted() throws TimeoutException, IOException {
    BuildStatus prior = project.apply(specification);
    Files.delete(project.getFolder().resolve("app/README.md"));

    PlanResponse<BuildStatus> plan = project.plan(specification, prior);

    assertThat(plan.getAction()).isEqualTo(ChangeAction.UPDATE);
    assertThat(plan.getStatus().getKey()).isNotEqualTo(prior.getKey());
  }

  @Test
  void failsOutsideAGitWorkTree() throws IOException {
    project.file("../outside/src/Main.txt", "one");
    specification.setDir("../outside");

    Throwable failure = catchThrowable(() -> project.plan(specification, null));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessageStartingWith(
        "git cannot list the tracked files in " + project.getFolder().resolveSibling("outside") + ", the default "
            + "inputs of a build. Set inputs on the build to list them: ");
  }
}
