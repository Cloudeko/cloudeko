package dev.cloudeko.publishing.plugins;

import dev.cloudeko.common.ContentDigest;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundleEntry;
import dev.cloudeko.publishing.PathSource;
import io.vertx.core.Future;
import java.util.List;
import java.util.Map;

final class EntryDigest {

  private final ContentDigest digest;

  EntryDigest(ContentDigest digest) {
    this.digest = digest;
  }

  Future<Void> addAll(BundleContext context, Map<String, String> entries) {
    List<String> paths = List.copyOf(entries.keySet());
    List<Future<String>> digests = paths.stream().map(path -> digest.digest(entries.get(path))).toList();
    return Future.all(digests).compose(_ -> {
      for (int index = 0; index < paths.size(); index++) {
        String path = paths.get(index);
        context.add(new BundleEntry(path, new PathSource(entries.get(path)), digests.get(index).result()));
      }
      return Future.succeededFuture();
    });
  }
}
