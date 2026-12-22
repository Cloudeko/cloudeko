package dev.cloudeko.publishing.plugins;

import dev.cloudeko.common.ContentDigest;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundlePlugin;
import dev.cloudeko.publishing.BundleStage;
import io.vertx.core.Future;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ProjectFileBundlePlugin implements BundlePlugin {

  @Override
  public String getName() {
    return "project-files";
  }

  @Override
  public BundleStage getStage() {
    return BundleStage.RESOLVE;
  }

  @Override
  public int getOrder() {
    return 300;
  }

  @Override
  public Future<Void> apply(BundleContext context) {
    String folder = context.getEnvironment().getFolder();
    Map<String, String> entries = new LinkedHashMap<>();
    context.getProject().getFiles().forEach(file -> entries.put(file, folder + "/" + file));
    return context.pack("artifacts").compose(artifacts -> {
      artifacts.forEach((path, source) -> {
        if (!path.startsWith(ArtifactBundlePlugin.FOLDER)) {
          entries.put(path, source);
        }
      });
      return new EntryDigest(ContentDigest.create(context.getVertx())).addAll(context, entries);
    });
  }
}
