package dev.cloudeko.model;

/**
 * A package that the update feed lists: an artifact whose URL contains a version variable.
 *
 * @param artifact the address of the artifact, such as {@code artifacts.weather}
 * @param variable the name of the version variable, such as {@code weather-version}
 * @param location where it was written, or {@code null} when it was built in code
 */
public record PackageDefinition(String name, ResourceAddress artifact, String variable, Location location) {
}
