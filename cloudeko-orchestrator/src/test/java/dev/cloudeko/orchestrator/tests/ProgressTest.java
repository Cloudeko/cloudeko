package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.plan.Target;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.Handler;
import io.vertx.junit5.VertxExtension;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class ProgressTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final List<String> calls = new ArrayList<>();
  private final FakeProvider fakeArtifacts = new FakeProvider(new ArtifactType(), calls);
  private final List<FakeProvider> fakes = List.of(fakeArtifacts, new FakeProvider(new BuildType(), calls),
      new FakeProvider(new SecretType(), calls), new FakeProvider(new WorkloadType(), calls));
  private final RecordingProgress progress = new RecordingProgress();
  private final Handler<Progress> throwing = _ -> {
    throw new IllegalStateException("the handler is broken");
  };

  private Environment dev(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    project.copy("weather");
    return orchestrators.deploy(project, fakes).environment("dev");
  }

  private Environment applied(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = dev(project, orchestrators);
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    return dev;
  }

  @Test
  void sendsThatThePlanStartedThenEachResourceItPlannedThenThePlan(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    dev(project, orchestrators).plan().progressHandler(progress).only(new ResourceAddress("workloads.proxy")).update()
        .await(TIMEOUT);

    assertThat(progress.getCalls()).containsExactly("plan started dev", "planning workloads.proxy",
        "planned workloads.proxy CREATE", "plan finished 1");
  }

  @Test
  void sendsTheEnvironmentTheChangeAndTheDurationOfEachPlannedResource(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    Plan plan = dev(project, orchestrators).plan().progressHandler(progress).only(new ResourceAddress(
        "workloads.proxy")).update().await(TIMEOUT);

    assertThat(progress.getEvents()).satisfiesExactly(
        started -> assertThat(started).isEqualTo(new Progress.PlanStarted("dev")),
        planning -> assertThat(planning).isEqualTo(new Progress.ResourcePlanning(new ResourceAddress(
            "workloads.proxy"))),
        planned -> assertThat(planned).isInstanceOfSatisfying(Progress.ResourcePlanned.class, resource -> {
          assertThat(resource.address()).isEqualTo(new ResourceAddress("workloads.proxy"));
          assertThat(resource.change().toJson()).isEqualTo(plan.getChanges().getFirst().toJson());
          assertThat(resource.took()).isPositive();
        }),
        finished -> assertThat(finished).isInstanceOfSatisfying(Progress.PlanFinished.class, made -> {
          assertThat(made.plan()).isSameAs(plan);
          assertThat(made.took()).isPositive();
        }));
  }

  @Test
  void sendsAResourceThatDoesNotChangeWithoutAChange(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applied(project, orchestrators);

    dev.plan().progressHandler(progress).only(new ResourceAddress("workloads.proxy")).update().await(TIMEOUT);

    assertThat(progress.getCalls()).containsExactly("plan started dev", "planning workloads.proxy",
        "planned workloads.proxy", "plan finished 0");
  }

  @Test
  void sendsEveryResourceOfAFullPlanBetweenItsStartAndItsEnd(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    dev(project, orchestrators).plan().progressHandler(progress).update().await(TIMEOUT);

    assertThat(progress.getCalls()).hasSize(32).startsWith("plan started dev").endsWith("plan finished 15");
    assertThat(progress.getCalls()).filteredOn(call -> call.startsWith("planned ")).hasSize(15).allMatch(
        call -> call.endsWith(" CREATE"));
  }

  @Test
  void sendsThatEachResourceStartsPlanningBeforeItIsPlanned(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    dev(project, orchestrators).plan().progressHandler(progress).update().await(TIMEOUT);

    List<String> calls = progress.getCalls();
    List<String> planning = calls.stream().filter(call -> call.startsWith("planning ")).toList();
    assertThat(planning).hasSize(15);
    for (String call : planning) {
      String address = call.substring("planning ".length());
      assertThat(calls.indexOf(call)).isLessThan(calls.indexOf("planned " + address + " CREATE"));
    }
  }

  @Test
  void sendsThatEachDeletionStartsPlanningBeforeItIsPlanned(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = applied(project, orchestrators);

    dev.plan().progressHandler(progress).only(new ResourceAddress("workloads.proxy")).destroy().await(TIMEOUT);

    assertThat(progress.getCalls()).containsExactly("plan started dev", "planning workloads.proxy",
        "planned workloads.proxy DELETE", "plan finished 1");
  }

  @Test
  void sendsEachChangeBeforeAndAfterItIsMadeThenTheApply(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = dev(project, orchestrators).progressHandler(progress);

    ApplyResult result = dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);

    List<String> applying = progress.getCalls().subList(32, progress.getCalls().size());
    assertThat(applying).containsSubsequence("change started workloads.frontend CREATE",
        "change finished workloads.frontend", "change started workloads.proxy CREATE",
        "change finished workloads.proxy").endsWith("apply finished 15");
    assertThat(applying).filteredOn(call -> call.startsWith("change started")).hasSize(15);
    assertThat(applying).filteredOn(call -> call.startsWith("change finished")).hasSize(15);
    assertThat(progress.getEvents().getLast()).isInstanceOfSatisfying(Progress.ApplyFinished.class, finished -> assertThat(
        finished.result()).isSameAs(result));
  }

  @Test
  void startsEachChangeBeforeItFinishes(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = dev(project, orchestrators).progressHandler(progress);

    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);

    List<String> applying = progress.getCalls();
    for (String call : applying.stream().filter(call -> call.startsWith("change started ")).toList()) {
      String address = call.substring("change started ".length(), call.lastIndexOf(' '));
      assertThat(applying.indexOf(call)).isLessThan(applying.indexOf("change finished " + address));
    }
  }

  @Test
  void measuresEachChangeAndTheWholeApply(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = dev(project, orchestrators).progressHandler(progress);

    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);

    List<Duration> changes = progress.getEvents().stream().filter(Progress.ChangeFinished.class::isInstance).map(
        Progress.ChangeFinished.class::cast).map(Progress.ChangeFinished::took).toList();
    Duration apply = ((Progress.ApplyFinished) progress.getEvents().getLast()).took();
    assertThat(changes).hasSize(15).allMatch(Duration::isPositive);
    assertThat(changes).allMatch(change -> change.compareTo(apply) <= 0);
  }

  @Test
  void sendsTheChangeAsThePlanHasIt(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = dev(project, orchestrators).progressHandler(progress);
    Plan plan = dev.plan().update().await(TIMEOUT);

    dev.apply(plan).await(TIMEOUT);

    List<ResourceChange> started = progress.getEvents().stream().filter(Progress.ChangeStarted.class::isInstance).map(
        event -> ((Progress.ChangeStarted) event).change()).toList();
    assertThat(started).hasSize(15).allMatch(plan.getChanges()::contains);
  }

  @Test
  void sendsTheDeletionOfEachResourceForADestroy(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applied(project, orchestrators).progressHandler(progress);

    dev.apply(dev.plan().destroy().await(TIMEOUT)).await(TIMEOUT);

    assertThat(progress.getCalls()).startsWith("plan started dev").contains("plan finished 15").endsWith(
        "apply finished 15");
    assertThat(progress.getCalls()).filteredOn(call -> call.startsWith("planned ")).hasSize(15).allMatch(
        call -> call.endsWith(" DELETE"));
    assertThat(progress.getCalls()).filteredOn(call -> call.startsWith("change started ")).hasSize(15).allMatch(
        call -> call.endsWith(" DELETE"));
    assertThat(progress.getCalls()).containsSubsequence("change started workloads.proxy DELETE",
        "change finished workloads.proxy", "change started workloads.frontend DELETE");
  }

  @Test
  void sendsThatThePlanFailedAndNothingElse(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = dev(project, orchestrators);

    catchThrowable(() -> dev.plan().progressHandler(progress).only(new ResourceAddress("workloads.wether")).update()
        .await(TIMEOUT));

    assertThat(progress.getCalls()).containsExactly("plan started dev", "failed: workloads.wether is neither a "
        + "resource of the target {os=linux, arch=x64, env=dev} nor in the state.");
    assertThat(progress.getEvents().getLast()).isInstanceOfSatisfying(Progress.OperationFailed.class, failed -> assertThat(
        failed.took()).isPositive());
  }

  @Test
  void sendsWhichChangeFailedThenThatTheApplyFailed(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = dev(project, orchestrators).progressHandler(progress);
    fakeArtifacts.fail("artifacts.proxy-config");

    Throwable failure = catchThrowable(() -> dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT));

    assertThat(progress.getCalls()).contains("change finished artifacts.proxy-config: artifacts.proxy-config "
        + "failed: the fake fails to apply artifacts.proxy-config").endsWith("failed: artifacts.proxy-config failed: "
            + "the fake fails to apply artifacts.proxy-config")
        .noneMatch(call -> call.startsWith("apply finished"));
    assertThat(progress.getEvents().getLast()).isInstanceOfSatisfying(Progress.OperationFailed.class, failed -> assertThat(
        failed.failure()).isSameAs(failure));
    assertThat(progress.getEvents()).filteredOn(Progress.ChangeFinished.class::isInstance)
        .map(Progress.ChangeFinished.class::cast)
        .filteredOn(finished -> finished.failure() != null).singleElement().satisfies(finished -> assertThat(finished
            .change().getAddress()).isEqualTo(new ResourceAddress("artifacts.proxy-config")));
  }

  @Test
  void sendsThatAnApplyForAnotherTargetFailedBeforeAnyChange(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = dev(project, orchestrators);
    Plan plan = dev.plan().update().await(TIMEOUT).setTarget(new Target().addLabel("os", "windows"));
    dev.progressHandler(progress);

    catchThrowable(() -> dev.apply(plan).await(TIMEOUT));

    assertThat(progress.getCalls()).singleElement().asString().startsWith("failed: The plan is for the target ");
  }

  @Test
  void sendsEveryEventToEachHandlerOfTheEnvironment(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    RecordingProgress second = new RecordingProgress();
    Environment dev = dev(project, orchestrators).progressHandler(progress).progressHandler(second);

    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);

    assertThat(second.getCalls()).hasSize(63).isEqualTo(progress.getCalls());
  }

  @Test
  void sendsThePlanToEachHandlerOfThePlanBuilderThenToThoseOfTheEnvironment(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    List<String> order = new CopyOnWriteArrayList<>();
    RecordingProgress second = new RecordingProgress();
    Environment dev = dev(project, orchestrators).progressHandler(_ -> order.add("environment"));

    dev.plan().progressHandler(progress).progressHandler(second).progressHandler(_ -> order.add("plan")).only(
        new ResourceAddress("workloads.proxy")).update().await(TIMEOUT);

    assertThat(second.getCalls()).hasSize(4).isEqualTo(progress.getCalls());
    assertThat(order).containsExactly("plan", "environment", "plan", "environment", "plan", "environment", "plan",
        "environment");
  }

  @Test
  void sendsTheHandlerOfAPlanBuilderNothingOfTheApply(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = dev(project, orchestrators);

    dev.apply(dev.plan().progressHandler(progress).update().await(TIMEOUT)).await(TIMEOUT);

    assertThat(progress.getCalls()).hasSize(32).last().isEqualTo("plan finished 15");
  }

  @Test
  void appliesAndTellsTheOtherHandlersWhenAHandlerThrows(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    List<Throwable> reported = new CopyOnWriteArrayList<>();
    orchestrators.getVertx().exceptionHandler(reported::add);
    Environment dev = dev(project, orchestrators).progressHandler(throwing).progressHandler(progress);

    ApplyResult result = dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    orchestrators.getVertx().exceptionHandler(null);

    assertThat(result.getChanges()).hasSize(15);
    assertThat(progress.getCalls()).hasSize(63).endsWith("apply finished 15");
    assertThat(reported).hasSize(63).allSatisfy(failure -> assertThat(failure).hasMessage("the handler is broken"));
  }

  @Test
  void plansWhenAHandlerOfThePlanThrows(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    List<Throwable> reported = new CopyOnWriteArrayList<>();
    orchestrators.getVertx().exceptionHandler(reported::add);

    Plan plan = dev(project, orchestrators).plan().progressHandler(throwing).progressHandler(progress).update().await(
        TIMEOUT);
    orchestrators.getVertx().exceptionHandler(null);

    assertThat(plan.getChanges()).hasSize(15);
    assertThat(progress.getCalls()).hasSize(32).endsWith("plan finished 15");
    assertThat(reported).hasSize(32);
  }

  @Test
  void sendsNothingToAHandlerAddedAfterTheApply(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    applied(project, orchestrators).progressHandler(progress);

    assertThat(progress.getEvents()).isEmpty();
  }

  @Test
  void sendsTheEventsOfAPlanAndItsApplyInTheirOrder(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    ResourceAddress proxy = new ResourceAddress("workloads.proxy");
    Environment dev = applied(project, orchestrators).progressHandler(progress);
    Plan plan = dev.plan().only(proxy).replace(proxy).update().await(TIMEOUT);

    dev.apply(plan).await(TIMEOUT);

    assertThat(progress.getEvents()).extracting(event -> event.getClass().getSimpleName()).containsExactly(
        "PlanStarted", "ResourcePlanning", "ResourcePlanned", "PlanFinished", "ChangeStarted", "ChangeFinished",
        "ApplyFinished");
    assertThat(progress.getEvents().get(5)).isInstanceOfSatisfying(Progress.ChangeFinished.class, finished -> {
      assertThat(finished.change().getAction()).isEqualTo(ChangeAction.REPLACE);
      assertThat(finished.failure()).isNull();
    });
  }
}
