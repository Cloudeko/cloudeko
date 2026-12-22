package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.model.EnvironmentDefinition;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluatorImpl;
import dev.cloudeko.orchestrator.graph.ApplyGraph;
import dev.cloudeko.orchestrator.graph.ApplyGraphBuilder;
import dev.cloudeko.orchestrator.graph.BaseGraphBuilder;
import dev.cloudeko.orchestrator.graph.EvaluationContextImpl;
import dev.cloudeko.orchestrator.graph.PlanGraph;
import dev.cloudeko.orchestrator.provider.ProviderRegistry;
import dev.cloudeko.orchestrator.state.DigestKeyFile;
import dev.cloudeko.orchestrator.state.State;
import dev.cloudeko.orchestrator.state.StateStore;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.PackageChange;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.Target;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.file.AsyncFile;
import io.vertx.core.internal.VertxInternal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

final class GraphRunner {

  private final ApplicationInternal application;
  private final EnvironmentDefinition definition;
  private final Project project;
  private final ProviderRegistry registry;
  private final Target target;
  private final StateStore store;
  private final DigestKeyFile digestKeyFile;
  private final LiveWatcher watcher;
  private final List<Handler<Progress>> handlers = new CopyOnWriteArrayList<>();

  GraphRunner(ApplicationInternal application, EnvironmentDefinition definition, ProviderRegistry registry,
      StateStore store, DigestKeyFile digestKeyFile, Target target, LiveWatcher watcher) {
    this.application = application;
    this.definition = definition;
    this.project = application.getProject();
    this.registry = registry;
    this.target = target;
    this.store = store;
    this.digestKeyFile = digestKeyFile;
    this.watcher = watcher;
  }

  void addProgressHandler(Handler<Progress> handler) {
    handlers.add(handler);
  }

  OperationProgress progress(List<Handler<Progress>> first) {
    List<Handler<Progress>> all = new ArrayList<>(first);
    all.addAll(handlers);
    return new OperationProgress(((VertxInternal) application.getVertx()).getOrCreateContext(), all);
  }

  Future<Plan> plan(Function<KeyEvaluator, BaseGraphBuilder<?, PlanGraph>> builder, List<PackageChange> packages,
      List<Handler<Progress>> planHandlers) {
    OperationProgress progress = progress(planHandlers);
    return application.checkFolder(definition).transform(checked -> checked.succeeded() ? plan(builder, packages,
        progress) : progress.fail(checked.cause()));
  }

  private Future<Plan> plan(Function<KeyEvaluator, BaseGraphBuilder<?, PlanGraph>> builder,
      List<PackageChange> packages, OperationProgress progress) {
    progress.handle(new Progress.PlanStarted(definition.name()));
    Future<State> state = application.getValidator().validate(target).compose(_ -> store.read());
    Future<KeyEvaluator> keys = state.compose(read -> newKeys(read, packages));
    Future<PlanGraph> graph = keys.compose(read -> builder.apply(read).project(project).state(state.result()).build());
    Future<EvaluationContextImpl> context = graph.compose(_ -> registry.read(state.result()))
        .map(attributes -> new EvaluationContextImpl(registry, state.result(), attributes, keys.result(), null,
            progress));
    return context.compose(walked -> graph.result().walk(walked))
        .compose(planned -> watcher.planned(planned.setPackages(packages), context.result().getFingerprints()))
        .transform(result -> progress.finish(result, Progress.PlanFinished::new));
  }

  Future<ApplyResult> apply(Plan plan) {
    OperationProgress progress = progress(List.of());
    if (!target.equals(plan.getTarget())) {
      return progress.fail(new IllegalArgumentException("The plan is for the target " + plan.getTarget()
          + ", and the environment's target is " + target + "."));
    }
    Future<AsyncFile> lock = application.checkFolder(definition).compose(_ -> store.lock());
    return lock.compose(_ -> applyLocked(plan, progress))
        .eventually(() -> lock.succeeded() ? lock.result().close() : Future.succeededFuture())
        .compose(result -> plan.isDestroy() ? store.delete().map(result) : Future.succeededFuture(result))
        .transform(result -> progress.finish(result, Progress.ApplyFinished::new))
        .compose(result -> watcher.applied(plan, result));
  }

  Future<Map<ResourceAddress, String>> fingerprints() {
    Future<State> state = store.read();
    return state.compose(read -> newKeys(read, List.of())).compose(keys -> new FingerprintReader(project, registry,
        keys).read(state.result()));
  }

  Future<KeyEvaluator> newKeys(State state, List<PackageChange> packages) {
    List<PackageChange> installed = new ArrayList<>();
    state.packagesByName().forEach((name, version) -> installed.add(version.toChange(name, null)));
    installed.addAll(packages);
    Map<String, Value<?>> values = new LinkedHashMap<>(definition.values());
    for (PackageChange change : installed) {
      values.put(project.getUpdates().packages().get(change.getName()).variable(), new Literal<>(change
          .getVersion()));
      project.getArtifactLock().put(change.getUrl(), change.getDigest());
    }
    return digestKeyFile.read(state.resourcesByAddress().isEmpty())
        .map(key -> new KeyEvaluatorImpl(project, registry.getSections(), target, values, key));
  }

  private Future<ApplyResult> applyLocked(Plan plan, OperationProgress progress) {
    Future<State> state = store.read();
    Future<KeyEvaluator> keys = state.compose(read -> newKeys(read, plan.getPackages()));
    Future<ApplyGraph> graph = keys.compose(read -> new ApplyGraphBuilder(read).plan(plan).project(project).state(
        state.result()).build());
    return graph.compose(_ -> registry.read(state.result()))
        .map(attributes -> new EvaluationContextImpl(registry, state.result(), attributes, keys.result(), store,
            progress))
        .compose(context -> graph.result().walk(context));
  }
}
