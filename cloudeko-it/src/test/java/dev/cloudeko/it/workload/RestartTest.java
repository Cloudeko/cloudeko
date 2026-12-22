package dev.cloudeko.it.workload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.it.OrchestratorDeployer;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class RestartTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private ChainProject chain;
  private long basePid;
  private long middlePid;
  private long topPid;

  @BeforeEach
  void applyChain(ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws IOException, TimeoutException {
    chain = new ChainProject(project);
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    dev.plan().update().compose(dev::apply).await(TIMEOUT);
    basePid = chain.findPid(dev, "base");
    middlePid = chain.findPid(dev, "middle");
    topPid = chain.findPid(dev, "top");
    orchestrators.undeploy();
  }

  @Test
  void restartsEveryAlwaysThatDependsOnAReplacedWorkloadInGraphOrder(ProjectFolder project,
      OrchestratorDeployer orchestrators, ServiceDeployment services) throws TimeoutException {
    chain.setGreetings("hello", "top");
    Environment dev = orchestrators.deploy(project, services).environment("dev");

    Plan plan = dev.plan().update().await(TIMEOUT);
    ApplyResult result = dev.apply(plan).await(TIMEOUT);

    assertThat(plan.getChanges())
        .extracting(change -> change.getAddress().toString(), ResourceChange::getAction, ResourceChange::getReasons)
        .containsExactly(tuple("workloads.base", ChangeAction.REPLACE, List.of("env")), tuple("workloads.middle",
            ChangeAction.RESTART, List.of("workloads.base")),
            tuple("workloads.top", ChangeAction.RESTART, List.of(
                "workloads.middle")));
    assertThat(result.getChanges()).extracting(ResourceChange::getAction).containsExactly(ChangeAction.REPLACE,
        ChangeAction.RESTART, ChangeAction.RESTART);
    assertThat(List.of(chain.findPid(dev, "base"), chain.findPid(dev, "middle"), chain.findPid(dev, "top")))
        .doesNotContain(basePid, middlePid, topPid);
    assertThat(chain.findStart(dev, "base")).isBefore(chain.findStart(dev, "middle"));
    assertThat(chain.findStart(dev, "middle")).isBefore(chain.findStart(dev, "top"));
    assertThat(chain.readStatePid("middle")).isEqualTo(chain.findPid(dev, "middle"));
    assertThat(chain.readStatePid("top")).isEqualTo(chain.findPid(dev, "top"));
  }

  @Test
  void plansNothingAfterTheRestarts(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    chain.setGreetings("hello", "top");
    Environment dev = orchestrators.deploy(project, services).environment("dev");

    dev.plan().update().compose(dev::apply).await(TIMEOUT);

    assertThat(dev.plan().update().await(TIMEOUT).getChanges()).isEmpty();
    assertThat(orchestrators.deploy(project, services).environment("dev").plan().update().await(TIMEOUT)
        .getChanges()).isEmpty();
  }

  @Test
  void runsNoOnceAgainThatWaitsForAReplacedWorkload(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    chain.setGreetings("hello", "top");
    Environment dev = orchestrators.deploy(project, services).environment("dev");

    ApplyResult result = dev.plan().update().compose(dev::apply).await(TIMEOUT);

    assertThat(result.getChanges()).extracting(change -> change.getAddress().toString()).doesNotContain(
        "workloads.report");
    assertThat(chain.getRuns()).hasContent("ran");
  }

  @Test
  void restartsNothingThatAReplacedWorkloadDependsOn(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    chain.setGreetings("base", "hello");
    Environment dev = orchestrators.deploy(project, services).environment("dev");

    Plan plan = dev.plan().update().await(TIMEOUT);
    dev.apply(plan).await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(change -> change.getAddress().toString(), ResourceChange::getAction)
        .containsExactly(tuple("workloads.top", ChangeAction.REPLACE));
    assertThat(chain.findPid(dev, "base")).isEqualTo(basePid);
    assertThat(chain.findPid(dev, "middle")).isEqualTo(middlePid);
    assertThat(chain.findPid(dev, "top")).isNotEqualTo(topPid);
  }

  @Test
  void restartsWhatDependsOnAWorkloadReplacedOnRequest(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");

    Plan plan = dev.plan().replace(new ResourceAddress("workloads.middle")).update().await(TIMEOUT);
    dev.apply(plan).await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(change -> change.getAddress().toString(), ResourceChange::getAction)
        .containsExactly(tuple("workloads.middle", ChangeAction.REPLACE), tuple("workloads.top",
            ChangeAction.RESTART));
    assertThat(chain.findPid(dev, "base")).isEqualTo(basePid);
    assertThat(chain.findPid(dev, "middle")).isNotEqualTo(middlePid);
    assertThat(chain.findPid(dev, "top")).isNotEqualTo(topPid);
    assertThat(chain.getRuns()).hasContent("ran");
  }
}
