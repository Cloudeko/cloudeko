package dev.cloudeko.runtime;

import dev.cloudeko.model.Resource;

/**
 * The provider of one section in {@code cloudeko.yaml}. It creates, changes, reads, and deletes what the evaluated keys
 * of a resource describe. The attributes that it returns are kept in the state, without the sensitive ones.
 *
 * @param <R> the class of the section's resources
 * @param <K> the specification of a resource, its keys once evaluated
 * @param <A> the status of a resource, its attributes
 */
public interface Provider<R extends Resource, K, A> extends ResourcePlanner<K, A>, ResourceReader<A>, ResourceWriter<K, A> {

  ResourceType<R, K, A> getType();
}
