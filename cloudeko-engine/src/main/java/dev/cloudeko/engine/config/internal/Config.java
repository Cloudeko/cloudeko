package dev.cloudeko.engine.config.internal;

import dev.cloudeko.engine.Target;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The application as {@code cloudeko.yaml} declares it. Every selector in it names only declared labels and values.
 *
 * @param labels each label's values, with {@code env} and the names of the environments
 * @param targets each target's labels, without {@code env}
 * @param resourcesByAddress each resource by {@code section.name}, in the order of the file
 */
public record Config(String name, String version, Map<String, Set<String>> labels, List<Target> targets,
    Map<String, EnvironmentDefinition> environments, Map<String, VariableDefinition> variables,
    Map<String, Resource> resourcesByAddress) {
}
