package dev.cloudeko.publishing.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.cloudeko.model.Project;
import dev.cloudeko.plan.Target;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundleEntry;
import dev.cloudeko.publishing.BundlePipeline;
import dev.cloudeko.publishing.BundleStage;
import dev.cloudeko.publishing.GeneratedSource;
import dev.cloudeko.publishing.impl.BundlePipelineImpl;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class BundlePipelineTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final List<String> runs = new ArrayList<>();
  private BundleContext context;

  @BeforeEach
  void createContext(Vertx vertx, @TempDir Path folder) {
    context = BundleContext.create(vertx, new Project().setName("weather").setVersion("1.0.0"), new TestEnvironment(),
        new Target().addLabel("os", "linux"), "/dist", folder.toString());
  }

  private TestBundlePlugin adding(String name, BundleStage stage, int order) {
    return new TestBundlePlugin(name, stage, order, plugin -> {
      runs.add(name);
      plugin.add(new BundleEntry(name, new GeneratedSource(Buffer.buffer(name)), "sha256:" + name));
      return Future.succeededFuture();
    });
  }

  @Test
  void runsPluginsByStageThenByOrder() throws TimeoutException {
    TestBundlePlugin archive = adding("archive", BundleStage.WRITE, 200);
    TestBundlePlugin manifest = adding("manifest", BundleStage.GENERATE, 1000);
    TestBundlePlugin folder = adding("folder", BundleStage.WRITE, 100);
    TestBundlePlugin artifacts = adding("artifacts", BundleStage.RESOLVE, 100);
    TestBundlePlugin minify = adding("minify", BundleStage.TRANSFORM, 1);
    TestBundlePlugin launchers = adding("launchers", BundleStage.GENERATE, 100);

    BundlePipeline pipeline = new BundlePipelineImpl(List.of(archive, manifest, folder, artifacts, minify, launchers));

    pipeline.run(context).await(TIMEOUT);

    assertThat(runs).containsExactly("artifacts", "minify", "launchers", "manifest", "folder", "archive");
  }

  @Test
  void keepsPluginsOfTheSameStageAndOrderInTheOrderTheyCame() throws TimeoutException {
    BundlePipeline pipeline = new BundlePipelineImpl(List.of(adding("second", BundleStage.RESOLVE, 100), adding(
        "first", BundleStage.RESOLVE, 100)));

    pipeline.run(context).await(TIMEOUT);

    assertThat(runs).containsExactly("second", "first");
  }

  @Test
  void runsEachPluginOverTheSameContextInItsOrder() throws TimeoutException {
    BundlePipeline pipeline = new BundlePipelineImpl(List.of(adding("manifest", BundleStage.GENERATE, 1000), adding(
        "artifacts", BundleStage.RESOLVE, 100)));

    pipeline.run(context).await(TIMEOUT);

    assertThat(runs).containsExactly("artifacts", "manifest");
    assertThat(context.getEntries()).extracting(BundleEntry::path).containsExactly("artifacts", "manifest");
  }

  @Test
  void succeedsWithoutPlugins() throws TimeoutException {
    new BundlePipelineImpl(List.of()).run(context).await(TIMEOUT);

    assertThat(context.getEntries()).isEmpty();
  }

  @Test
  void startsAPluginOnlyOnceThePluginBeforeItIsDone() throws TimeoutException {
    Promise<Void> download = Promise.promise();
    TestBundlePlugin slow = new TestBundlePlugin("slow", BundleStage.RESOLVE, 100, _ -> {
      runs.add("slow");
      return download.future();
    });
    Future<Void> run = new BundlePipelineImpl(List.of(slow, adding("manifest", BundleStage.GENERATE, 100))).run(
        context);

    assertThat(runs).containsExactly("slow");

    download.complete();
    run.await(TIMEOUT);

    assertThat(runs).containsExactly("slow", "manifest");
  }

  @Test
  void stopsAtTheFirstFailureAndNamesThePlugin() {
    IOException failure = new IOException("No space left on device");
    TestBundlePlugin broken = new TestBundlePlugin("folder", BundleStage.WRITE, 100, _ -> Future.failedFuture(failure));
    BundlePipeline pipeline = new BundlePipelineImpl(List.of(adding("manifest", BundleStage.GENERATE, 100), broken,
        adding("archive", BundleStage.WRITE, 200)));

    assertThatThrownBy(() -> pipeline.run(context).await(TIMEOUT)).isInstanceOf(IllegalStateException.class)
        .hasMessage("The bundle plugin folder failed: No space left on device").hasCause(failure);
    assertThat(runs).containsExactly("manifest");
  }

  @Test
  void failsWhenAPluginThrows() {
    TestBundlePlugin throwing = new TestBundlePlugin("artifacts", BundleStage.RESOLVE, 100, _ -> {
      throw new IllegalArgumentException("The bundle already holds cloudeko.");
    });
    BundlePipeline pipeline = new BundlePipelineImpl(List.of(throwing, adding("manifest", BundleStage.GENERATE,
        100)));

    assertThatThrownBy(() -> pipeline.run(context).await(TIMEOUT)).isInstanceOf(IllegalStateException.class)
        .hasMessage("The bundle plugin artifacts failed: The bundle already holds cloudeko.").hasCauseInstanceOf(
            IllegalArgumentException.class);
    assertThat(runs).isEmpty();
  }

  @Test
  void runsNoPluginAfterAFailureOfAnEarlierStage() {
    TestBundlePlugin broken = new TestBundlePlugin("artifacts", BundleStage.RESOLVE, 100, _ -> Future.failedFuture(
        "unreachable"));
    BundlePipeline pipeline = new BundlePipelineImpl(List.of(adding("folder", BundleStage.WRITE, 100), broken));

    assertThatThrownBy(() -> pipeline.run(context).await(TIMEOUT)).hasMessage(
        "The bundle plugin artifacts failed: unreachable");
    assertThat(runs).isEmpty();
    assertThat(context.getEntries()).isEmpty();
  }

  @Test
  void findsPluginsThroughServiceLoader(Vertx vertx) throws TimeoutException {
    BundlePipeline pipeline = BundlePipeline.create(vertx);

    pipeline.run(context).await(TIMEOUT);

    assertThat(context.getEntries()).extracting(BundleEntry::path).containsExactly("loaded.txt");
  }
}
