package dev.cloudeko.publishing.plugins;

import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundleEntry;
import dev.cloudeko.publishing.BundlePlugin;
import dev.cloudeko.publishing.BundleStage;
import dev.cloudeko.publishing.PathSource;
import io.vertx.core.Future;
import java.util.Map;

public final class ArtifactBundlePlugin implements BundlePlugin {

  static final String FOLDER = "artifacts/sha256/";

  @Override
  public String getName() {
    return "artifacts";
  }

  @Override
  public BundleStage getStage() {
    return BundleStage.RESOLVE;
  }

  @Override
  public int getOrder() {
    return 100;
  }

  @Override
  public Future<Void> apply(BundleContext context) {
    return context.pack("artifacts").compose(entries -> add(context, entries));
  }

  private Future<Void> add(BundleContext context, Map<String, String> entries) {
    entries.forEach((path, source) -> {
      if (path.startsWith(FOLDER)) {
        context.add(new BundleEntry(path, new PathSource(source), "sha256:" + path.substring(FOLDER.length())));
      }
    });
    return Future.succeededFuture();
  }
}
