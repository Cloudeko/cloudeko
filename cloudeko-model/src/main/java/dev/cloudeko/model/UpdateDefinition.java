package dev.cloudeko.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The signed feed that lists the package versions for a project: the section {@code updates}.
 *
 * @param feed the URL of {@code feed.json}, whose signature is at the same URL with {@code .sig} appended
 * @param key the public key that checks the feed signature, such as {@code ed25519:Kq3v...}, in base64
 * @param packages each package by its name
 * @param location where it was written, or {@code null} when it was built in code
 */
public record UpdateDefinition(String feed, String key, Map<String, PackageDefinition> packages, Location location) {

  public UpdateDefinition {
    packages = Collections.unmodifiableMap(new LinkedHashMap<>(packages));
  }
}
