package dev.cloudeko.publishing.plugins;

import dev.cloudeko.common.ContentDigest;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundlePlugin;
import dev.cloudeko.publishing.BundleStage;
import io.vertx.core.Future;
import java.util.LinkedHashMap;
import java.util.Map;

public final class LauncherBundlePlugin implements BundlePlugin {

  @Override
  public String getName() {
    return "launchers";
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
    Map<String, String> entries = new LinkedHashMap<>();
    entries.put("cloudeko", context.getDistributionFolder() + "/cloudeko");
    entries.put("cloudeko.ps1", context.getDistributionFolder() + "/cloudeko.ps1");
    return new EntryDigest(ContentDigest.create(context.getVertx())).addAll(context, entries);
  }
}
