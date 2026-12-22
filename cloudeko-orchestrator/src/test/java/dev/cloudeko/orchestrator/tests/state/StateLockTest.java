package dev.cloudeko.orchestrator.tests.state;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.orchestrator.state.StateStore;
import dev.cloudeko.orchestrator.state.StateStoreImpl;
import dev.cloudeko.plan.Target;
import io.vertx.core.Vertx;
import io.vertx.core.file.AsyncFile;
import io.vertx.junit5.VertxExtension;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class StateLockTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  @TempDir
  private Path folder;
  private Path data;
  private StateStore store;

  @BeforeEach
  void createStore(Vertx vertx) {
    data = folder.resolve("data");
    store = new StateStoreImpl(vertx, data.toString(), "weather", "1.0.0", new Target().addLabel("os", "linux")
        .addLabel("arch", "x64").addLabel("env", "dev"));
  }

  @Test
  void createsTheDataFolderToLock() throws TimeoutException {
    store.lock().await(TIMEOUT).close().await(TIMEOUT);

    assertThat(Files.isRegularFile(data.resolve("state.lock"))).isTrue();
  }

  @Test
  void failsToLockWhileTheLockIsHeld() throws TimeoutException {
    AsyncFile lock = store.lock().await(TIMEOUT);

    assertThat(catchThrowable(() -> store.lock().await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessage("Another apply holds the lock " + data.resolve("state.lock") + ".");
    lock.close().await(TIMEOUT);
  }

  @Test
  void locksAgainOnceTheLockIsClosed() throws TimeoutException {
    store.lock().await(TIMEOUT).close().await(TIMEOUT);

    AsyncFile lock = store.lock().await(TIMEOUT);

    assertThat(lock).isNotNull();
    lock.close().await(TIMEOUT);
  }
}
