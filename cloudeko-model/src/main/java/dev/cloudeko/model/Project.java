package dev.cloudeko.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An application: its name, version, {@link ArtifactLock}, update feed, target labels, environments, variables,
 * resources, and the files it was read from. Each environment name is also a value of the label {@code env}, which the
 * labels never declare.
 */
public class Project {

  private final Map<String, List<String>> labels = new LinkedHashMap<>();
  private final List<Map<String, String>> targets = new ArrayList<>();
  private final Map<String, EnvironmentDefinition> environments = new LinkedHashMap<>();
  private final Map<String, VariableDefinition> variables = new LinkedHashMap<>();
  private final Map<ResourceAddress, Resource> resources = new LinkedHashMap<>();
  private final List<String> files = new ArrayList<>();
  private final ArtifactLock artifactLock = new ArtifactLock();
  private UpdateDefinition updates;
  private String name;
  private String version;

  public String getName() {
    return name;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public Project setName(String name) {
    this.name = name;
    return this;
  }

  public String getVersion() {
    return version;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public Project setVersion(String version) {
    this.version = version;
    return this;
  }

  /**
   * Declares a label and the values it may take, such as {@code os} and {@code linux} and {@code windows}.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Project addLabel(String label, List<String> values) {
    labels.put(label, List.copyOf(values));
    return this;
  }

  public Map<String, List<String>> getLabels() {
    return Collections.unmodifiableMap(labels);
  }

  /**
   * Adds a target that the project is locked and built for: a value for each label.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Project addTarget(Map<String, String> target) {
    targets.add(Collections.unmodifiableMap(new LinkedHashMap<>(target)));
    return this;
  }

  public List<Map<String, String>> getTargets() {
    return Collections.unmodifiableList(targets);
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public Project addEnvironment(EnvironmentDefinition environment) {
    environments.put(environment.name(), environment);
    return this;
  }

  public Map<String, EnvironmentDefinition> getEnvironments() {
    return Collections.unmodifiableMap(environments);
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public Project addVariable(VariableDefinition variable) {
    variables.put(variable.name(), variable);
    return this;
  }

  public Map<String, VariableDefinition> getVariables() {
    return Collections.unmodifiableMap(variables);
  }

  /**
   * Adds a resource.
   *
   * @return a reference to this, so the API can be used fluently
   * @throws IllegalArgumentException when the project has a resource with the same address
   */
  public Project add(Resource resource) {
    if (resources.putIfAbsent(resource.getAddress(), resource) != null) {
      throw new IllegalArgumentException("The project has " + resource.getAddress() + " already.");
    }
    return this;
  }

  /**
   * @return each resource by its address, in the order they were added
   */
  public Map<ResourceAddress, Resource> getResources() {
    return Collections.unmodifiableMap(resources);
  }

  /**
   * @return the update feed, or {@code null} when it has none
   */
  public UpdateDefinition getUpdates() {
    return updates;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public Project setUpdates(UpdateDefinition updates) {
    this.updates = updates;
    return this;
  }

  /**
   * @return the digest for each download URL, which {@code getArtifactLock().put(url, digest)} sets
   */
  public ArtifactLock getArtifactLock() {
    return artifactLock;
  }

  /**
   * Adds a file in the project folder that the project was read from, such as {@code cloudeko.yaml}.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Project addFile(String file) {
    files.add(file);
    return this;
  }

  /**
   * @return the files that the project was read from, relative to the project folder, or none when it was built in
   * code
   */
  public List<String> getFiles() {
    return Collections.unmodifiableList(files);
  }
}
