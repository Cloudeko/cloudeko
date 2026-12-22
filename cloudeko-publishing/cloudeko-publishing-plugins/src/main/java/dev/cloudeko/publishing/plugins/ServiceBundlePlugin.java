package dev.cloudeko.publishing.plugins;

import dev.cloudeko.common.ContentDigest;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundlePlugin;
import dev.cloudeko.publishing.BundleStage;
import io.vertx.core.Future;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ServiceBundlePlugin implements BundlePlugin {

  private static final List<String> BINARIES = List.of("cloudeko", "cloudeko-supervisor", "cloudeko-artifacts",
      "cloudeko-kms");

  @Override
  public String getName() {
    return "services";
  }

  @Override
  public BundleStage getStage() {
    return BundleStage.RESOLVE;
  }

  @Override
  public int getOrder() {
    return 400;
  }

  @Override
  public Future<Void> apply(BundleContext context) {
    String extension = "windows".equals(context.getTarget().getLabels().get("os")) ? ".exe" : "";
    String distribution = context.getDistributionFolder();
    Map<String, String> entries = new LinkedHashMap<>();
    BINARIES.forEach(binary -> entries.put("bin/" + binary + extension, distribution + "/bin/" + binary
        + extension));
    entries.put("services.yaml", distribution + "/services.yaml");
    return new EntryDigest(ContentDigest.create(context.getVertx())).addAll(context, entries);
  }
}
