package dev.cloudeko.runtime.local.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.common.ContentDigest;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.local.BuildSpecification;
import dev.cloudeko.runtime.local.BuildStatus;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class BuildsProviderTest {

  private BuildProject project;
  private BuildSpecification specification;

  @BeforeEach
  void createProject(Vertx vertx, @TempDir Path folder) throws IOException, InterruptedException {
    project = new BuildProject(vertx, folder, false).file(".gitignore", "out/\n")
        .file("app/src/Main.txt", "one")
        .file("app/README.md", "readme")
        .git("init", "-q")
        .git("add", ".");
    specification = project.specification("mkdir -p out; cat src/Main.txt > out/main.txt");
  }

  @Nested
  class Plan {

    @Test
    void plansACreateWithItsKeyBeforeItsFirstRun() throws TimeoutException, IOException {
      PlanResponse<BuildStatus> plan = project.plan(specification, null);

      assertThat(plan.getAction()).isEqualTo(ChangeAction.CREATE);
      assertThat(plan.getStatus().getKey()).matches("sha256:[0-9a-f]{64}");
      assertThat(plan.getStatus().getDir()).isEqualTo(project.getRunFolder(plan.getStatus().getKey()).toString());
      assertThat(plan.getStatus().getDigest()).isNull();
      assertThat(project.countRuns()).isZero();
    }

    @Test
    void plansTheKeyThatItsApplyHas() throws TimeoutException {
      String key = project.plan(specification, null).getStatus().getKey();

      assertThat(project.apply(specification).getKey()).isEqualTo(key);
    }

    @Test
    void hasTheDigestOfItsKeyDigestsAndItsInputsAsItsKey(Vertx vertx) throws TimeoutException {
      ContentDigest contentDigest = ContentDigest.create(vertx);
      String inputs = project.digest("app", List.of("README.md", "src/Main.txt"));
      JsonObject keys = new JsonObject().put("command", "sha256:1").put("dir", "sha256:2");

      String key = project.plan(specification, null, Map.of("dir", "sha256:2", "command", "sha256:1")).getStatus()
          .getKey();

      assertThat(key).isEqualTo(contentDigest.digest(Buffer.buffer(new JsonObject().put("keys", keys).put("inputs", inputs)
          .encode())));
    }

    @Test
    void plansAnUpdateWhenAKeyDigestChanges() throws TimeoutException {
      BuildStatus prior = project.apply(specification, Map.of("command", "sha256:1"));

      PlanResponse<BuildStatus> plan = project.plan(specification, prior, Map.of("command", "sha256:2"));

      assertThat(plan.getAction()).isEqualTo(ChangeAction.UPDATE);
      assertThat(plan.getStatus().getKey()).isNotEqualTo(prior.getKey());
      assertThat(plan.getStatus().getDigest()).isNull();
    }

    @Test
    void plansAnUpdateWhenAKeyDigestIsAdded() throws TimeoutException {
      BuildStatus prior = project.apply(specification, Map.of("command", "sha256:1"));

      PlanResponse<BuildStatus> plan = project.plan(specification, prior, Map.of("command", "sha256:1", "env",
          "sha256:3"));

      assertThat(plan.getAction()).isEqualTo(ChangeAction.UPDATE);
    }

    @Test
    void plansNoChangeForItsKeyDigestsInAnotherOrder() throws TimeoutException {
      Map<String, String> keyDigests = new LinkedHashMap<>();
      keyDigests.put("dir", "sha256:2");
      keyDigests.put("command", "sha256:1");
      BuildStatus prior = project.apply(specification, keyDigests);

      PlanResponse<BuildStatus> plan = project.plan(specification, prior, Map.of("command", "sha256:1", "dir",
          "sha256:2"));

      assertThat(plan.getAction()).isNull();
    }

    @Test
    void plansACreateWithNothingWhileAKeyIsUnknown() throws TimeoutException, IOException {
      PlanResponse<BuildStatus> plan = project.plan(specification.setCommand(null), null);

      assertThat(plan.getAction()).isEqualTo(ChangeAction.CREATE);
      assertThat(plan.getStatus().toJson()).isEmpty();
      assertThat(project.countRuns()).isZero();
    }

    @Test
    void plansACreateWithNothingWhileItsDirIsUnknown() throws TimeoutException {
      PlanResponse<BuildStatus> plan = project.plan(specification.setDir(null), null);

      assertThat(plan.getAction()).isEqualTo(ChangeAction.CREATE);
      assertThat(plan.getStatus().toJson()).isEmpty();
    }

    @Test
    void plansAnUpdateOfABuildWhileAKeyIsUnknown() throws TimeoutException {
      BuildStatus prior = project.apply(specification);

      PlanResponse<BuildStatus> plan = project.plan(specification.setOutputs(null), prior);

      assertThat(plan.getAction()).isEqualTo(ChangeAction.UPDATE);
      assertThat(plan.getStatus().getKey()).isNull();
    }
  }

  @Nested
  class Apply {

    @Test
    void runsItsCommandInItsFolder() throws TimeoutException, IOException {
      BuildStatus status = project.apply(specification.setCommand(List.of("sh", "-c", "mkdir out; pwd > out/pwd")));

      assertThat(project.read("app/out/pwd")).isEqualTo(project.getFolder().toRealPath().resolve("app") + "\n");
      assertThat(status.getDir()).isEqualTo(project.getRunFolder(status.getKey()).toString());
      assertThat(Path.of(status.getDir()).resolve("out/pwd")).hasContent(project.getFolder().toRealPath().resolve(
          "app") + "\n");
    }

    @Test
    void hasTheDigestOfItsOutputs() throws TimeoutException, IOException {
      BuildStatus status = project.apply(specification);

      assertThat(project.read("app/out/main.txt")).isEqualTo("one");
      assertThat(status.getDigest()).isEqualTo(project.digest("app", List.of("out/main.txt")));
      assertThat(project.countRuns()).isOne();
    }

    @Test
    void keepsItsDigestWhenARunMakesTheSameOutputs() throws TimeoutException, IOException {
      BuildStatus prior = project.apply(specification);
      project.file("app/README.md", "changed readme");

      BuildStatus status = project.apply(specification);

      assertThat(project.countRuns()).isEqualTo(2);
      assertThat(status.getKey()).isNotEqualTo(prior.getKey());
      assertThat(status.getDigest()).isEqualTo(prior.getDigest());
    }

    @Test
    void changesItsDigestWhenARunMakesOtherOutputs() throws TimeoutException, IOException {
      BuildStatus prior = project.apply(specification);
      project.file("app/src/Main.txt", "two");

      BuildStatus status = project.apply(specification);

      assertThat(project.read("app/out/main.txt")).isEqualTo("two");
      assertThat(status.getDigest()).isNotEqualTo(prior.getDigest());
    }
  }
}
