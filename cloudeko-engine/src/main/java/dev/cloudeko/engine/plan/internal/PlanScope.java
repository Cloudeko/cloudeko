package dev.cloudeko.engine.plan.internal;

import java.util.Set;

/**
 * What a plan is limited to.
 *
 * @param only the resources it plans with what depends on them, or every resource when it is empty
 * @param replace the resources it replaces even when nothing of them changed
 */
public record PlanScope(Set<String> only, Set<String> replace) {
}
