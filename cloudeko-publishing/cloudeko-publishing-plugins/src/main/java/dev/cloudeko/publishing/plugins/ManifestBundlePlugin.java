package dev.cloudeko.publishing.plugins;

import dev.cloudeko.common.ContentDigest;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundleEntry;
import dev.cloudeko.publishing.BundleManifest;
import dev.cloudeko.publishing.BundlePlugin;
import dev.cloudeko.publishing.BundleStage;
import dev.cloudeko.publishing.GeneratedSource;
import dev.cloudeko.publishing.PathSource;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.file.FileProps;
import io.vertx.core.file.FileSystem;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class ManifestBundlePlugin implements BundlePlugin {

  @Override
  public String getName() {
    return "manifest";
  }

  @Override
  public BundleStage getStage() {
    return BundleStage.GENERATE;
  }

  @Override
  public int getOrder() {
    return 1000;
  }

  @Override
  public Future<Void> apply(BundleContext context) {
    FileSystem fileSystem = context.getVertx().fileSystem();
    List<BundleEntry> entries = context.getEntries();
    List<Future<Boolean>> folders = entries.stream()
        .map(entry -> entry.source() instanceof PathSource(String path) ? fileSystem.lprops(path).map(
            FileProps::isDirectory) : Future.succeededFuture(false))
        .toList();
    return Future.all(folders).compose(_ -> {
      Map<String, String> files = new TreeMap<>();
      for (int index = 0; index < entries.size(); index++) {
        BundleEntry entry = entries.get(index);
        files.put(folders.get(index).result() ? entry.path() + "/" : entry.path(), entry.digest());
      }
      Buffer manifest = Buffer.buffer(new BundleManifest().setApplication(context.getProject().getName())
          .setVersion(context.getProject().getVersion())
          .setTarget(context.getTarget().getLabels())
          .setFiles(files)
          .toJson()
          .encodePrettily() + "\n");
      context.add(new BundleEntry(BundleManifest.FILE, new GeneratedSource(manifest), ContentDigest.create(context
          .getVertx()).digest(manifest)));
      return Future.succeededFuture();
    });
  }
}
