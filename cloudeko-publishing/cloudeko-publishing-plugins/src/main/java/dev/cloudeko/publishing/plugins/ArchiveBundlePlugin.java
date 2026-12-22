package dev.cloudeko.publishing.plugins;

import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundlePlugin;
import dev.cloudeko.publishing.BundleStage;
import io.vertx.core.Future;
import java.nio.file.Path;

public final class ArchiveBundlePlugin implements BundlePlugin {

  @Override
  public String getName() {
    return "archive";
  }

  @Override
  public BundleStage getStage() {
    return BundleStage.WRITE;
  }

  @Override
  public int getOrder() {
    return 200;
  }

  @Override
  public Future<Void> apply(BundleContext context) {
    Path folder = Path.of(context.getFolder());
    Archive archive = "windows".equals(context.getTarget().getLabels().get("os")) ? new ZipArchive()
        : new TarArchive();
    return context.getVertx().executeBlocking(() -> {
      archive.write(folder, folder.resolveSibling(folder.getFileName() + archive.getExtension()));
      return null;
    }, false);
  }
}
