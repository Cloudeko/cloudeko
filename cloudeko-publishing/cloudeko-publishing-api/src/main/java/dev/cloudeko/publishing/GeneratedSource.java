package dev.cloudeko.publishing;

import io.vertx.core.buffer.Buffer;

/**
 * A file made in memory.
 *
 * @param content its bytes
 */
public record GeneratedSource(Buffer content) implements BundleSource {
}
