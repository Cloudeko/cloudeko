package dev.cloudeko.runtime.local.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.local.BuildSpecification;
import dev.cloudeko.runtime.local.BuildStatus;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class BundledBuildTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private BuildProject bundle;
  private BuildSpecification specification;

  @BeforeEach
  void createBundle(Vertx vertx, @TempDir Path folder) throws IOException {
    bundle = new BuildProject(vertx, folder, true).file("app/out/main.txt", "one").file("app/out/lib/util.txt",
        "util");
    specification = bundle.specification("mkdir -p out; echo rebuilt > out/main.txt");
  }

  @Test
  void plansTheDigestOfTheOutputsThatItHolds() throws TimeoutException, IOException {
    PlanResponse<BuildStatus> plan = bundle.plan(specification, null);

    assertThat(plan.getAction()).isEqualTo(ChangeAction.CREATE);
    assertThat(plan.getStatus().getDir()).isEqualTo(bundle.getFolder().resolve("app").toString());
    assertThat(plan.getStatus().getKey()).isNull();
    assertThat(plan.getStatus().getDigest()).isEqualTo(bundle.digest("app", List.of("out/lib/util.txt",
        "out/main.txt")));
    assertThat(bundle.countRuns()).isZero();
  }

  @Test
  void hasNoFingerprintAndListsNoInputsOutsideAGitWorkTree() throws TimeoutException {
    assertThat(bundle.getProvider().fingerprint(specification).await(TIMEOUT)).isNull();
  }

  @Test
  void appliesWithoutRunningItsCommand() throws TimeoutException, IOException {
    BuildStatus status = bundle.apply(specification);

    assertThat(bundle.countRuns()).isZero();
    assertThat(bundle.read("app/out/main.txt")).isEqualTo("one");
    assertThat(status.getKey()).isNull();
    assertThat(status.getDigest()).isEqualTo(bundle.digest("app", List.of("out/lib/util.txt", "out/main.txt")));
    assertThat(bundle.getCacheFolder()).doesNotExist();
  }

  @Test
  void plansNoChangeWhenOnlyAnInputChanges() throws TimeoutException, IOException {
    bundle.file("app/src/Main.txt", "one");
    BuildStatus prior = bundle.apply(specification);
    bundle.file("app/src/Main.txt", "two");

    assertThat(bundle.plan(specification, prior).getAction()).isNull();
  }

  @Test
  void plansNoChangeWhileItsOutputsAreTheSame() throws TimeoutException {
    BuildStatus prior = bundle.apply(specification);

    PlanResponse<BuildStatus> plan = bundle.plan(specification, prior, Map.of("command", "sha256:other"));

    assertThat(plan.getAction()).isNull();
    assertThat(plan.getStatus().toJson()).isEqualTo(prior.toJson());
  }

  @Test
  void plansAnUpdateWhenAnotherBundleHasOtherOutputs() throws TimeoutException, IOException {
    BuildStatus prior = bundle.apply(specification);
    bundle.file("app/out/main.txt", "two");

    PlanResponse<BuildStatus> plan = bundle.plan(specification, prior);

    assertThat(plan.getAction()).isEqualTo(ChangeAction.UPDATE);
    assertThat(plan.getStatus().getDigest()).isNotEqualTo(prior.getDigest());
  }

  @Test
  void failsToPlanWhenItHoldsNoFileForAnOutput() {
    specification.setOutputs(List.of("out/**", "dist/**"));

    Throwable failure = catchThrowable(() -> bundle.plan(specification, null));

    assertThat(failure).isInstanceOf(FileNotFoundException.class).hasMessage("builds.app made no file for its "
        + "output dist/** in " + bundle.getFolder().resolve("app") + ".");
  }

  @Test
  void failsToApplyWhenItHoldsNoFileForAnOutput() throws IOException {
    bundle.deleteFolder("app/out");

    Throwable failure = catchThrowable(() -> bundle.apply(specification));

    assertThat(failure).isInstanceOf(FileNotFoundException.class).hasMessage("builds.app made no file for its "
        + "output out/** in " + bundle.getFolder().resolve("app") + ".");
    assertThat(bundle.countRuns()).isZero();
  }
}
