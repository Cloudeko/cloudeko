package dev.cloudeko.update;

import dev.cloudeko.common.Download;
import dev.cloudeko.model.UpdateDefinition;
import dev.cloudeko.update.impl.FeedVerifier;
import dev.cloudeko.update.impl.UpdateFeedImpl;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import java.util.List;

/**
 * The update feed that the {@code updates} section of a project names: {@code feed.json} at its URL, and
 * {@code feed.json.sig} beside it with the base64 Ed25519 signature for {@code feed.json}.
 *
 * <pre>{@code
 * {"packages": {"weather": [
 *   {"version": "1.2.0", "notes": "Hourly forecasts", "targets": {"linux-x64": {"sha256": "9f2c..."}}}
 * ]}}
 * }</pre>
 */
public interface UpdateFeed {

  static UpdateFeed create(Vertx vertx, UpdateDefinition updates) {
    return new UpdateFeedImpl(Download.create(vertx), new FeedVerifier(updates.key()), updates);
  }

  /**
   * Downloads the feed and its signature, and checks the signature.
   *
   * @return each package in {@code updates} with the versions the feed lists, newest first, or a failure when the
   * signature does not match the key or the feed does not have that JSON form
   */
  Future<List<Package>> read();
}
