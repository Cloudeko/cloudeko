package dev.cloudeko.publishing.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.Selector;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.Target;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundleEntry;
import dev.cloudeko.publishing.GeneratedSource;
import dev.cloudeko.publishing.PathSource;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.junit5.VertxExtension;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class BundleContextTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(10);

  private final Project project = new Project().setName("weather").setVersion("1.0.0").add(new Resource(
      new ResourceAddress("artifacts.java"))).add(new Resource(new ResourceAddress("artifacts.node")).setWhen(
          new Selector(Map.of("os", Set.of("linux")))))
      .add(new Resource(new ResourceAddress("artifacts.traefik"))
          .setWhen(new Selector(Map.of("os", Set.of("windows")))))
      .add(new Resource(new ResourceAddress(
          "builds.weather-jar")))
      .add(new Resource(new ResourceAddress("workloads.weather")));
  private final TestEnvironment environment = new TestEnvironment();
  private final Target target = new Target().addLabel("os", "linux").addLabel("arch", "x64");
  private final BundleEntry launcher = new BundleEntry("cloudeko", new PathSource("/dist/cloudeko"), "sha256:aa");
  private final BundleEntry manifest = new BundleEntry("bundle.json", new GeneratedSource(Buffer.buffer("{}")),
      "sha256:bb");
  private Vertx vertx;
  private Path folder;
  private BundleContext context;

  @BeforeEach
  void createContext(Vertx vertx, @TempDir Path folder) {
    this.vertx = vertx;
    this.folder = folder;
    context = BundleContext.create(vertx, project, environment, target, "/dist", folder.resolve(
        "weather-1.0.0-linux-x64").toString());
  }

  @Test
  void givesWhatItWasCreatedWith() {
    assertThat(context.getVertx()).isSameAs(vertx);
    assertThat(context.getProject()).isSameAs(project);
    assertThat(context.getEnvironment()).isSameAs(environment);
    assertThat(context.getTarget()).isSameAs(target);
    assertThat(context.getDistributionFolder()).isEqualTo("/dist");
  }

  @Test
  void makesTheFolderAbsoluteAndNormal() {
    String relative = Path.of("").toAbsolutePath().relativize(folder.resolve("bundle")).toString();

    BundleContext relativeContext = BundleContext.create(vertx, project, environment, target, "/dist",
        relative + "/../weather");

    assertThat(relativeContext.getFolder()).isEqualTo(folder.resolve("weather").toString());
  }

  @Test
  void startsWithNoEntries() {
    assertThat(context.getEntries()).isEmpty();
  }

  @Nested
  class Add {

    @Test
    void keepsEntriesInTheOrderTheyWereAdded() {
      context.add(launcher).add(manifest);

      assertThat(context.getEntries()).containsExactly(launcher, manifest);
    }

    @Test
    void failsOnAPathItAlreadyHolds() {
      context.add(launcher);
      BundleEntry other = new BundleEntry("cloudeko", new PathSource("/other/cloudeko"), "sha256:cc");

      assertThatThrownBy(() -> context.add(other)).isInstanceOf(IllegalArgumentException.class).hasMessage(
          "The bundle already holds cloudeko.");
      assertThat(context.getEntries()).containsExactly(launcher);
    }

    @Test
    void failsOnTheSameEntryTwice() {
      context.add(launcher);

      assertThatThrownBy(() -> context.add(launcher)).isInstanceOf(IllegalArgumentException.class);
      assertThat(context.getEntries()).containsExactly(launcher);
    }

    @Test
    void givesACopyOfTheEntries() {
      List<BundleEntry> entries = context.add(launcher).getEntries();

      context.add(manifest);

      assertThat(entries).containsExactly(launcher);
      assertThatThrownBy(() -> entries.add(manifest)).isInstanceOf(UnsupportedOperationException.class);
    }
  }

  @Nested
  class PlanArtifactsAndBuilds {

    @Test
    void plansTheArtifactsAndBuildsOfTheTarget() throws TimeoutException {
      Plan plan = context.plan().await(TIMEOUT);

      assertThat(plan.getEnvironment()).isEqualTo("production");
      assertThat(environment.getNeeded()).extracting(ResourceAddress::toString).containsExactly("artifacts.java",
          "artifacts.node", "builds.weather-jar");
    }

    @Test
    void plansNothingWithoutArtifactsOrBuilds() throws TimeoutException {
      BundleContext empty = BundleContext.create(vertx, new Project().setName("weather").setVersion("1.0.0"),
          environment, target, "/dist", folder.toString());

      empty.plan().await(TIMEOUT);

      assertThat(environment.getNeeded()).isEmpty();
    }
  }

  @Nested
  class Pack {

    @Test
    void mergesTheFilesOfEachResourceOfTheSection() throws TimeoutException {
      environment.putFiles("artifacts.java", Map.of("artifacts/sha256/aa", "/cache/aa")).putFiles("artifacts.node",
          Map.of("artifacts/sha256/bb", "/cache/bb", "frontend/dist", "/project/frontend/dist"));

      Map<String, String> files = context.pack("artifacts").await(TIMEOUT);

      assertThat(files).containsExactly(entry("artifacts/sha256/aa", "/cache/aa"), entry("artifacts/sha256/bb",
          "/cache/bb"), entry("frontend/dist", "/project/frontend/dist"));
    }

    @Test
    void packsOnlyTheSectionItNames() throws TimeoutException {
      environment.putFiles("builds.weather-jar", Map.of("weather/target/weather.jar", "/project/weather.jar"));

      Map<String, String> files = context.pack("builds").await(TIMEOUT);

      assertThat(files).containsExactly(entry("weather/target/weather.jar", "/project/weather.jar"));
    }

    @Test
    void packsNothingOfASectionWithoutResources() throws TimeoutException {
      BundleContext empty = BundleContext.create(vertx, new Project().setName("weather").setVersion("1.0.0"),
          environment, target, "/dist", folder.toString());

      assertThat(empty.pack("builds").await(TIMEOUT)).isEmpty();
    }

    @Test
    void failsOnAResourceThatTheStateDoesNotHold() {
      environment.putFiles("artifacts.java", Map.of("artifacts/sha256/aa", "/cache/aa"));

      assertThatThrownBy(() -> context.pack("artifacts").await(TIMEOUT)).isInstanceOf(
          IllegalArgumentException.class).hasMessage(
              "artifacts.node is not a resource in the state of the environment, so it has no files.");
    }

    @Test
    void failsOnASectionThatIsNotArtifactsOrBuilds() {
      assertThatThrownBy(() -> context.pack("workloads").await(TIMEOUT)).isInstanceOf(
          IllegalArgumentException.class).hasMessage(
              "A bundle has no files of the section workloads. It has only the files of artifacts and builds.");
    }
  }

  @Nested
  class Replace {

    @Test
    void replacesAnEntryWithAnotherOfTheSamePath() {
      context.add(launcher).add(manifest);
      BundleEntry changed = new BundleEntry("cloudeko", new GeneratedSource(Buffer.buffer("#!/bin/sh")), "sha256:cc");

      context.replace(launcher, changed);

      assertThat(context.getEntries()).containsExactlyInAnyOrder(changed, manifest);
    }

    @Test
    void movesAnEntryToAnotherPath() {
      context.add(launcher);
      BundleEntry moved = new BundleEntry("bin/cloudeko", launcher.source(), launcher.digest());

      context.replace(launcher, moved);

      assertThat(context.getEntries()).containsExactly(moved);
    }

    @Test
    void failsOnAnEntryItDoesNotHold() {
      context.add(manifest);

      assertThatThrownBy(() -> context.replace(launcher, launcher)).isInstanceOf(IllegalArgumentException.class)
          .hasMessage("The bundle holds no entry cloudeko to replace.");
      assertThat(context.getEntries()).containsExactly(manifest);
    }

    @Test
    void failsOnAnEntryWhosePathHoldsAnotherEntry() {
      context.add(launcher);
      BundleEntry stale = new BundleEntry("cloudeko", launcher.source(), "sha256:00");

      assertThatThrownBy(() -> context.replace(stale, stale)).isInstanceOf(IllegalArgumentException.class)
          .hasMessage("The bundle holds no entry cloudeko to replace.");
      assertThat(context.getEntries()).containsExactly(launcher);
    }

    @Test
    void failsOnAPathAnotherEntryHoldsAndKeepsTheEntry() {
      context.add(launcher).add(manifest);
      BundleEntry taken = new BundleEntry("bundle.json", launcher.source(), launcher.digest());

      assertThatThrownBy(() -> context.replace(launcher, taken)).isInstanceOf(IllegalArgumentException.class)
          .hasMessage("The bundle already holds bundle.json.");
      assertThat(context.getEntries()).containsExactlyInAnyOrder(launcher, manifest);
    }
  }
}
