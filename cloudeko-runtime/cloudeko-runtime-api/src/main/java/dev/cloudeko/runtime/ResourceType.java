package dev.cloudeko.runtime;

import dev.cloudeko.model.Resource;
import io.vertx.core.json.JsonObject;
import java.util.Set;

/**
 * The resources of one section, such as {@code workloads}: their model class, how their annotations become the typed
 * keys that the provider accepts, and how their attributes are stored as JSON in the state.
 *
 * @param <R> the class of the model's resources, such as {@code Workload}
 * @param <K> the keys
 * @param <A> the attributes
 */
public interface ResourceType<R extends Resource, K, A> {

  /**
   * @return the section, such as {@code workloads}
   */
  String getSection();

  /**
   * @return the class that every resource of the section has
   */
  Class<R> getResourceClass();

  /**
   * @return the attributes that a plan shows as {@code (sensitive)} and the state never keeps
   */
  Set<String> getSensitive();

  /**
   * Builds the keys of a resource from its annotations. It reads each value with one call to {@code reader}, with the
   * name of its key. A key with an unknown value is {@code null}.
   *
   * @throws dev.cloudeko.model.ProjectException naming the location of the resource or the value, when an annotation
   * that the section requires is missing, when two annotations contradict each other, or when a known value is not one
   * that the section accepts
   */
  K specify(R resource, KeyReader reader);

  A attributesFromJson(JsonObject json);

  JsonObject toJson(A attributes);
}
