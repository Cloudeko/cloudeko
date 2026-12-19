package dev.cloudeko.engine.impl;

import dev.cloudeko.engine.ApplyResult;
import dev.cloudeko.engine.BundleInfo;
import dev.cloudeko.engine.Environment;
import dev.cloudeko.engine.EnvironmentEvent;
import dev.cloudeko.engine.EnvironmentEventType;
import dev.cloudeko.engine.EnvironmentMode;
import dev.cloudeko.engine.Plan;
import dev.cloudeko.engine.PlanBuilder;
import dev.cloudeko.engine.Secrets;
import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.Workloads;
import dev.cloudeko.engine.config.internal.EnvironmentDefinition;
import dev.cloudeko.engine.config.internal.Node;
import dev.cloudeko.engine.plan.impl.ApplierImpl;
import dev.cloudeko.engine.plan.impl.PlannerImpl;
import dev.cloudeko.engine.plan.internal.Applier;
import dev.cloudeko.engine.plan.internal.ApplyException;
import dev.cloudeko.engine.plan.internal.PlanScope;
import dev.cloudeko.engine.plan.internal.PlannedChanges;
import dev.cloudeko.engine.plan.internal.Planner;
import dev.cloudeko.engine.provider.impl.SecretFile;
import dev.cloudeko.engine.provider.internal.ProviderRegistry;
import dev.cloudeko.engine.store.impl.StateStoreImpl;
import dev.cloudeko.engine.store.internal.StateStore;
import io.vertx.core.AsyncResult;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.streams.ReadStream;
import java.util.Map;
import java.util.UUID;

final class EnvironmentImpl implements Environment {

  private final Vertx vertx;
  private final ApplicationImpl application;
  private final EnvironmentDefinition definition;
  private final Target machine;
  private final Target target;
  private final Planner planner;
  private final Applier applier;
  private final Workloads workloads;
  private final Secrets secrets;
  private final String eventAddress = "cloudeko.engine.environment." + UUID.randomUUID();

  EnvironmentImpl(Vertx vertx, ApplicationImpl application, EnvironmentDefinition definition, Target machine,
      ProviderRegistry registry) {
    this.vertx = vertx;
    this.application = application;
    this.definition = definition;
    this.machine = machine;
    this.target = new Target(machine).addLabel("env", definition.name());
    StateStore store = new StateStoreImpl(vertx.fileSystem(), application.getOptions().getDataFolder(), application
        .getName(), application.getVersion(), target);
    this.planner = new PlannerImpl(application.getConfig(), application.getCompiler(), application.getValidator(),
        registry, store, target, application.getDigestKeyFile());
    this.applier = new ApplierImpl(application.getConfig(), application.getCompiler(), registry, store, target,
        application.getDigestKeyFile());
    this.workloads = new WorkloadsImpl(application.getClients().supervisor(), store, application.getConfig(), target);
    this.secrets = new SecretsImpl(new SecretFile(vertx.fileSystem(), application.getClients().keys(), application
        .getOptions().getDataFolder()), application.getConfig());
  }

  @Override
  public String getName() {
    return definition.name();
  }

  @Override
  public EnvironmentMode getMode() {
    return definition.mode();
  }

  @Override
  public Target getTarget() {
    return new Target(target);
  }

  @Override
  public String getFolder() {
    return application.getOptions().getProjectFolder();
  }

  @Override
  public BundleInfo getBundle() {
    return null;
  }

  @Override
  public PlanBuilder plan() {
    return new PlanBuilderImpl(this);
  }

  @Override
  public Workloads workloads() {
    return workloads;
  }

  @Override
  public Secrets secrets() {
    return secrets;
  }

  @Override
  public ReadStream<EnvironmentEvent> events() {
    return new EventStream(vertx.eventBus().localConsumer(eventAddress));
  }

  Future<Plan> update(PlanScope scope) {
    return readValues().compose(values -> planner.update(values, scope)).<Plan> map(changes -> new PlanImpl(this,
        changes)).transform(this::publishPlan);
  }

  Future<Plan> destroy(PlanScope scope) {
    return readValues().compose(values -> planner.destroy(values, scope)).<Plan> map(changes -> new PlanImpl(this,
        changes)).transform(this::publishPlan);
  }

  Future<ApplyResult> apply(PlannedChanges changes) {
    return applier.apply(changes).transform(this::publishApply);
  }

  private Future<Map<String, Node>> readValues() {
    if (!application.getConfig().targets().contains(machine)) {
      return Future.failedFuture(new IllegalStateException("targets of cloudeko.yaml has no target " + machine
          + ", the target of this machine."));
    }
    return application.getReader().readValues(application.getOptions().getProjectFolder() + "/" + definition
        .values());
  }

  /**
   * Publishes the event of a plan, and passes its result on.
   */
  private Future<Plan> publishPlan(AsyncResult<Plan> result) {
    EnvironmentEvent event = result.succeeded() ? new EnvironmentEvent().setType(EnvironmentEventType.PLANNED)
        .setChanges(result.result().getChanges())
        : new EnvironmentEvent().setType(EnvironmentEventType.FAILED)
            .setMessage(result.cause().getMessage());
    vertx.eventBus().publish(eventAddress, event.toJson());
    return result.succeeded() ? Future.succeededFuture(result.result()) : Future.failedFuture(result.cause());
  }

  /**
   * Publishes the event of an apply, and passes its result on.
   */
  private Future<ApplyResult> publishApply(AsyncResult<ApplyResult> result) {
    EnvironmentEvent event;
    if (result.succeeded()) {
      event = new EnvironmentEvent().setType(EnvironmentEventType.APPLIED).setChanges(result.result().getChanges());
    } else {
      event = new EnvironmentEvent().setType(EnvironmentEventType.FAILED).setMessage(result.cause().getMessage());
      if (result.cause() instanceof ApplyException failure) {
        event.setAddress(failure.getAddress());
      }
    }
    vertx.eventBus().publish(eventAddress, event.toJson());
    return result.succeeded() ? Future.succeededFuture(result.result()) : Future.failedFuture(result.cause());
  }
}
