package dev.cloudeko.publishing;

/**
 * A file or folder of a bundle.
 *
 * @param path its path in the bundle, with {@code /} between names
 * @param source its content
 * @param digest the SHA-256 digest of its content, which the manifest lists
 */
public record BundleEntry(String path, BundleSource source, String digest) {
}
