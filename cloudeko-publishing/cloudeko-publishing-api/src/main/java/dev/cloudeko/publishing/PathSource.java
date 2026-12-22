package dev.cloudeko.publishing;

/**
 * A file or folder on the disk, copied into the bundle as it is.
 *
 * @param path its absolute path
 */
public record PathSource(String path) implements BundleSource {
}
