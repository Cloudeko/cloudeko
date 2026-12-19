package dev.cloudeko.engine.plan.impl;

import dev.cloudeko.engine.Change;
import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.ConfigValidator;
import dev.cloudeko.engine.config.internal.ExpressionCompiler;
import dev.cloudeko.engine.config.internal.Node;
import dev.cloudeko.engine.plan.internal.PlanScope;
import dev.cloudeko.engine.plan.internal.PlannedChanges;
import dev.cloudeko.engine.plan.internal.Planner;
import dev.cloudeko.engine.plan.internal.ResourceChange;
import dev.cloudeko.engine.plan.internal.ResourceGraph;
import dev.cloudeko.engine.provider.internal.ProviderRegistry;
import dev.cloudeko.engine.store.internal.ResourceState;
import dev.cloudeko.engine.store.internal.State;
import dev.cloudeko.engine.store.internal.StateStore;
import io.vertx.core.Future;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.crypto.SecretKey;

public final class PlannerImpl implements Planner {

  private final Config config;
  private final ExpressionCompiler compiler;
  private final ConfigValidator validator;
  private final ProviderRegistry registry;
  private final StateStore store;
  private final Target target;
  private final DigestKeyFile digestKeyFile;

  public PlannerImpl(Config config, ExpressionCompiler compiler, ConfigValidator validator, ProviderRegistry registry,
      StateStore store, Target target, DigestKeyFile digestKeyFile) {
    this.config = config;
    this.compiler = compiler;
    this.validator = validator;
    this.registry = registry;
    this.store = store;
    this.target = target;
    this.digestKeyFile = digestKeyFile;
  }

  @Override
  public Future<PlannedChanges> update(Map<String, Node> values, PlanScope scope) {
    Future<State> state = validator.validate(target, values).compose(_ -> store.read());
    return state.compose(read -> digestKeyFile.read(read.resourcesByAddress().isEmpty())).compose(
        digestKey -> planUpdate(values, scope, state.result(), digestKey));
  }

  @Override
  public Future<PlannedChanges> destroy(Map<String, Node> values, PlanScope scope) {
    return validator.validate(target, values).compose(_ -> store.read()).compose(state -> planDestroy(values, scope,
        state));
  }

  private Future<PlannedChanges> planUpdate(Map<String, Node> values, PlanScope scope, State state,
      SecretKey digestKey) {
    try {
      KeyEvaluator evaluator = new KeyEvaluator(config, compiler, registry.getSchemas(), target, values, digestKey);
      ResourceGraph graph = new ResourceGraphBuilder(config, compiler, target, values).build();
      checkScope(scope, graph, state);
      List<ResourceChange> deletions = planDeletions(orphans(scope, graph, state), state);
      return new UpdatePlan(config, evaluator, graph, registry, state, scope).plan(values, deletions);
    } catch (ConfigException | IllegalArgumentException e) {
      return Future.failedFuture(e);
    }
  }

  private Future<PlannedChanges> planDestroy(Map<String, Node> values, PlanScope scope, State state) {
    try {
      ResourceGraph graph = new ResourceGraphBuilder(config, compiler, target, values).build();
      checkScope(scope, graph, state);
      Set<String> selected = scope.only().isEmpty() ? state.resourcesByAddress().keySet()
          : graph.reach(scope
              .only());
      List<String> addresses = new ArrayList<>(orphans(scope, graph, state));
      graph.getOrder().reversed().stream().filter(address -> selected.contains(address) && state
          .resourcesByAddress().containsKey(address)).forEach(addresses::add);
      return Future.succeededFuture(new PlannedChanges(state.serial(), values, planDeletions(addresses, state), Map
          .of()));
    } catch (ConfigException | IllegalArgumentException e) {
      return Future.failedFuture(e);
    }
  }

  private void checkScope(PlanScope scope, ResourceGraph graph, State state) {
    Set<String> addresses = new LinkedHashSet<>(scope.only());
    addresses.addAll(scope.replace());
    for (String address : addresses) {
      if (!graph.getOrder().contains(address) && !state.resourcesByAddress().containsKey(address)) {
        throw new IllegalArgumentException(address + " is neither a resource of the target " + target
            + " nor in the state.");
      }
    }
  }

  /**
   * Returns the resources of the state that the config no longer has for the target, the last applied first.
   */
  private List<String> orphans(PlanScope scope, ResourceGraph graph, State state) {
    return state.resourcesByAddress().keySet().stream().filter(address -> !graph.getOrder().contains(address) && (scope
        .only().isEmpty() || scope.only().contains(address))).toList().reversed();
  }

  private List<ResourceChange> planDeletions(List<String> addresses, State state) {
    List<ResourceChange> changes = new ArrayList<>();
    for (String address : addresses) {
      ResourceState resource = state.resourcesByAddress().get(address);
      Change change = new Change().setAction(ChangeAction.DELETE).setAddress(address).setReasons(List.of()).setBefore(
          registry.getSchema(resource.section()).mask(resource.attributes()));
      changes.add(new ResourceChange(change, resource.section(), resource.attributes(), false));
    }
    return changes;
  }
}
