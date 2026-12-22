package dev.cloudeko.model;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.core.json.JsonObject;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

/**
 * The SHA-256 digest for each download URL in a project, as {@code cloudeko.lock} stores it: a JSON object that maps
 * each URL to its digest, such as {@code "sha256:9f2c..."}, sorted by URL. A URL has the same content wherever it is
 * used, so each URL has one entry. Creating a lock from JSON throws {@link IllegalArgumentException} when a value is
 * not a SHA-256 digest.
 */
@DataObject
public final class ArtifactLock {

  private final Map<String, String> digests = new TreeMap<>();

  public ArtifactLock() {
  }

  public ArtifactLock(JsonObject json) {
    json.forEach(entry -> put(entry.getKey(), String.valueOf(entry.getValue())));
  }

  /**
   * Sets the digest for a URL, and replaces the digest it had.
   *
   * @param digest {@code sha256:} followed by 64 lowercase hexadecimal digits
   * @return a reference to this, so the API can be used fluently
   * @throws IllegalArgumentException when the digest is not a SHA-256 digest
   */
  public ArtifactLock put(String url, String digest) {
    if (!digest.matches("sha256:[0-9a-f]{64}")) {
      throw new IllegalArgumentException("The digest of " + url + " in cloudeko.lock is not sha256: followed by 64 "
          + "lowercase hexadecimal digits.");
    }
    digests.put(url, digest);
    return this;
  }

  /**
   * Returns the digest for a URL.
   *
   * @return the digest, or {@code null} when the URL has none
   */
  public String get(String url) {
    return digests.get(url);
  }

  /**
   * @return each URL with its digest, sorted by URL
   */
  public Map<String, String> getDigests() {
    return Collections.unmodifiableMap(digests);
  }

  public JsonObject toJson() {
    return new JsonObject(new TreeMap<>(digests));
  }
}
