package dev.cloudeko.engine.tests.engine;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.engine.Application;
import dev.cloudeko.engine.Change;
import dev.cloudeko.engine.Environment;
import dev.cloudeko.engine.EnvironmentEvent;
import dev.cloudeko.engine.EnvironmentEventType;
import dev.cloudeko.engine.Plan;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

class EventsTest extends EngineTest {

  private final List<EnvironmentEvent> events = new CopyOnWriteArrayList<>();

  private void awaitEvents(int count) throws TimeoutException {
    while (events.size() < count) {
      vertx.timer(10).await(TIMEOUT);
    }
  }

  @Test
  void emitsAPlanWithItsChanges() throws TimeoutException {
    Environment dev = environment("dev");
    dev.events().handler(events::add);

    Plan plan = dev.plan().update().await(TIMEOUT);
    awaitEvents(1);

    assertThat(events).hasSize(1);
    assertThat(events.getFirst().getType()).isEqualTo(EnvironmentEventType.PLANNED);
    assertThat(events.getFirst().getChanges()).extracting(Change::toJson).isEqualTo(plan.getChanges().stream().map(
        Change::toJson).toList());
  }

  @Test
  void emitsAnApplyWithItsChanges() throws TimeoutException {
    Environment dev = environment("dev");
    Plan plan = dev.plan().update().await(TIMEOUT);
    dev.events().handler(events::add);

    plan.apply().await(TIMEOUT);
    awaitEvents(1);

    assertThat(events.getFirst().getType()).isEqualTo(EnvironmentEventType.APPLIED);
    assertThat(events.getFirst().getChanges()).hasSize(13);
  }

  @Test
  void emitsAFailedApplyWithTheResourceThatFailed() throws TimeoutException {
    providers.get("files").fail("files.routes");
    Environment dev = environment("dev");
    Plan plan = dev.plan().update().await(TIMEOUT);
    dev.events().handler(events::add);

    plan.apply().otherwiseEmpty().await(TIMEOUT);
    awaitEvents(1);

    assertThat(events.getFirst().getType()).isEqualTo(EnvironmentEventType.FAILED);
    assertThat(events.getFirst().getAddress()).isEqualTo("files.routes");
    assertThat(events.getFirst().getMessage()).isEqualTo("files.routes failed: the fake fails to apply files.routes");
  }

  @Test
  void emitsAFailedPlanWithoutAResource() throws TimeoutException {
    Environment dev = environment("dev");
    dev.events().handler(events::add);

    dev.plan().only("workloads.nothing").update().otherwiseEmpty().await(TIMEOUT);
    awaitEvents(1);

    assertThat(events.getFirst().getType()).isEqualTo(EnvironmentEventType.FAILED);
    assertThat(events.getFirst().getAddress()).isNull();
    assertThat(events.getFirst().getMessage()).startsWith("workloads.nothing is neither");
  }

  @Test
  void emitsADestroy() throws TimeoutException {
    Environment dev = environment("dev");
    dev.plan().update().await(TIMEOUT).apply().await(TIMEOUT);
    dev.events().handler(events::add);

    dev.plan().destroy().await(TIMEOUT).apply().await(TIMEOUT);
    awaitEvents(2);

    assertThat(events).extracting(EnvironmentEvent::getType).containsExactly(EnvironmentEventType.PLANNED,
        EnvironmentEventType.APPLIED);
  }

  @Test
  void stopsWhenItsHandlerIsRemoved() throws TimeoutException {
    Environment dev = environment("dev");
    List<EnvironmentEvent> others = new CopyOnWriteArrayList<>();
    dev.events().handler(events::add);
    dev.events().handler(others::add).handler(null);

    dev.plan().update().await(TIMEOUT);
    awaitEvents(1);
    vertx.timer(50).await(TIMEOUT);

    assertThat(others).isEmpty();
  }

  @Test
  void emitsOnlyTheEventsOfItsEnvironment() throws TimeoutException {
    Application application = deploy();
    application.environment("production").events().handler(events::add);
    List<EnvironmentEvent> devEvents = new CopyOnWriteArrayList<>();
    application.environment("dev").events().handler(devEvents::add);

    application.environment("dev").plan().update().await(TIMEOUT);
    while (devEvents.isEmpty()) {
      vertx.timer(10).await(TIMEOUT);
    }
    vertx.timer(50).await(TIMEOUT);

    assertThat(events).isEmpty();
  }
}
