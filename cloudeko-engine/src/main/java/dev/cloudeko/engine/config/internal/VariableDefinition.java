package dev.cloudeko.engine.config.internal;

/**
 * A variable as {@code cloudeko.yaml} declares it.
 *
 * @param type the type of its value, which is only {@code string} for now
 * @param defaultValue the value when the values file of an environment gives none, or {@code null} when there is no
 * default
 * @param description what it is for, or {@code null} when the file does not say
 */
public record VariableDefinition(String name, String type, Node defaultValue, String description, Location location) {
}
