package dev.cloudeko.publishing.plugins;

import dev.cloudeko.common.ContentDigest;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundlePlugin;
import dev.cloudeko.publishing.BundleStage;
import io.vertx.core.Future;

public final class BuildOutputBundlePlugin implements BundlePlugin {

  @Override
  public String getName() {
    return "build-outputs";
  }

  @Override
  public BundleStage getStage() {
    return BundleStage.RESOLVE;
  }

  @Override
  public int getOrder() {
    return 200;
  }

  @Override
  public Future<Void> apply(BundleContext context) {
    return context.pack("builds")
        .compose(entries -> new EntryDigest(ContentDigest.create(context.getVertx())).addAll(context, entries));
  }
}
