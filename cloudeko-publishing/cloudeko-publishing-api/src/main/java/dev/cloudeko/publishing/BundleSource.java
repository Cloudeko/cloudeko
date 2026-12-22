package dev.cloudeko.publishing;

/**
 * The content of a bundle entry: a file or folder on the disk, or bytes made in memory.
 */
public sealed interface BundleSource permits PathSource, GeneratedSource {
}
