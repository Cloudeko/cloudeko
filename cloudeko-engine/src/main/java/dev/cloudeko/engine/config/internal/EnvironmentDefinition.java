package dev.cloudeko.engine.config.internal;

import dev.cloudeko.engine.EnvironmentMode;

/**
 * An environment as {@code cloudeko.yaml} declares it.
 *
 * @param values the path of its values file as written, relative to the folder of {@code cloudeko.yaml}
 */
public record EnvironmentDefinition(String name, EnvironmentMode mode, String values, Location location) {
}
