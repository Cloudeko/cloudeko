package dev.cloudeko.engine.plan.impl;

import dev.cloudeko.engine.ApplyResult;
import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.ExpressionCompiler;
import dev.cloudeko.engine.plan.internal.Applier;
import dev.cloudeko.engine.plan.internal.PlannedChanges;
import dev.cloudeko.engine.plan.internal.ResourceGraph;
import dev.cloudeko.engine.provider.internal.ProviderRegistry;
import dev.cloudeko.engine.store.internal.State;
import dev.cloudeko.engine.store.internal.StateStore;
import io.vertx.core.Future;
import javax.crypto.SecretKey;

public final class ApplierImpl implements Applier {

  private final Config config;
  private final ExpressionCompiler compiler;
  private final ProviderRegistry registry;
  private final StateStore store;
  private final Target target;
  private final DigestKeyFile digestKeyFile;

  public ApplierImpl(Config config, ExpressionCompiler compiler, ProviderRegistry registry, StateStore store,
      Target target, DigestKeyFile digestKeyFile) {
    this.config = config;
    this.compiler = compiler;
    this.registry = registry;
    this.store = store;
    this.target = target;
    this.digestKeyFile = digestKeyFile;
  }

  @Override
  public Future<ApplyResult> apply(PlannedChanges changes) {
    return store.lock().compose(lock -> applyLocked(changes).eventually(lock::close));
  }

  private Future<ApplyResult> applyLocked(PlannedChanges changes) {
    Future<State> state = store.read();
    return state.compose(read -> digestKeyFile.read(read.resourcesByAddress().isEmpty())).compose(
        digestKey -> applyTo(state.result(), changes, digestKey));
  }

  private Future<ApplyResult> applyTo(State state, PlannedChanges changes, SecretKey digestKey) {
    if (state.serial() != changes.serial()) {
      return Future.failedFuture(new IllegalStateException("The state changed since the plan: its serial is "
          + state.serial() + ", and the plan was made at " + changes.serial() + "."));
    }
    try {
      KeyEvaluator evaluator = new KeyEvaluator(config, compiler, registry.getSchemas(), target, changes.values(),
          digestKey);
      ResourceGraph graph = new ResourceGraphBuilder(config, compiler, target, changes.values()).build();
      return new Rollout(config, evaluator, graph, registry, store, state, changes).start();
    } catch (ConfigException e) {
      return Future.failedFuture(e);
    }
  }
}
