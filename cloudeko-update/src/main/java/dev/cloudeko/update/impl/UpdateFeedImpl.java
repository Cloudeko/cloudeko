package dev.cloudeko.update.impl;

import dev.cloudeko.common.Download;
import dev.cloudeko.model.UpdateDefinition;
import dev.cloudeko.update.Package;
import dev.cloudeko.update.PackageVersion;
import dev.cloudeko.update.UpdateFeed;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.json.DecodeException;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class UpdateFeedImpl implements UpdateFeed {

  private final Download download;
  private final FeedVerifier verifier;
  private final UpdateDefinition updates;

  public UpdateFeedImpl(Download download, FeedVerifier verifier, UpdateDefinition updates) {
    this.download = download;
    this.verifier = verifier;
    this.updates = updates;
  }

  @Override
  public Future<List<Package>> read() {
    Future<Buffer> feed = download.get(updates.feed());
    Future<Buffer> signature = feed.compose(_ -> download.get(updates.feed() + ".sig"));
    return signature.compose(read -> verifier.verify(updates.feed(), feed.result(), read)).compose(this::parse);
  }

  private Future<List<Package>> parse(Buffer content) {
    try {
      JsonObject listed = new JsonObject(content).getJsonObject("packages");
      if (listed == null) {
        throw new IllegalArgumentException("it has no packages");
      }
      List<Package> packages = new ArrayList<>();
      for (String name : updates.packages().keySet()) {
        JsonArray versions = listed.getJsonArray(name, new JsonArray());
        packages.add(new Package().setName(name).setVersions(versions.stream().map(this::version).toList()));
      }
      return Future.succeededFuture(packages);
    } catch (DecodeException | ClassCastException | IllegalArgumentException e) {
      return Future.failedFuture(new IOException("The update feed " + updates.feed() + " is not a feed: "
          + e.getMessage(), e));
    }
  }

  private PackageVersion version(Object listed) {
    if (!(listed instanceof JsonObject json)) {
      throw new IllegalArgumentException("it has a version that is not an object");
    }
    Map<String, String> digests = new LinkedHashMap<>();
    JsonObject targets = json.getJsonObject("targets");
    if (targets == null) {
      throw new IllegalArgumentException("it has a version without its targets");
    }
    targets.forEach(target -> digests.put(target.getKey(), "sha256:" + requireDigest(target
        .getValue() instanceof JsonObject digest ? digest.getValue("sha256") : null)));
    return new PackageVersion().setVersion(require(json.getValue("version"), "a version without its version"))
        .setNotes((String) json.getValue("notes")).setDigests(digests);
  }

  private String requireDigest(Object value) {
    if (!(value instanceof String text) || !text.matches("[0-9a-f]{64}")) {
      throw new IllegalArgumentException("it has a target without its sha256, or one that is not 64 lowercase "
          + "hexadecimal digits");
    }
    return text;
  }

  private String require(Object value, String problem) {
    if (!(value instanceof String text) || !text.matches("[0-9A-Za-z.+_-]+")) {
      throw new IllegalArgumentException("it has " + problem + ", or one that is not a word");
    }
    return text;
  }
}
