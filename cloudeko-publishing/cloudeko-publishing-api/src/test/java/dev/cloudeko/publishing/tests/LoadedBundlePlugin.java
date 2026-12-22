package dev.cloudeko.publishing.tests;

import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundleEntry;
import dev.cloudeko.publishing.BundlePlugin;
import dev.cloudeko.publishing.BundleStage;
import dev.cloudeko.publishing.GeneratedSource;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;

public final class LoadedBundlePlugin implements BundlePlugin {

  @Override
  public String getName() {
    return "loaded";
  }

  @Override
  public BundleStage getStage() {
    return BundleStage.GENERATE;
  }

  @Override
  public int getOrder() {
    return 100;
  }

  @Override
  public Future<Void> apply(BundleContext context) {
    context.add(new BundleEntry("loaded.txt", new GeneratedSource(Buffer.buffer("loaded")), "sha256:loaded"));
    return Future.succeededFuture();
  }
}
