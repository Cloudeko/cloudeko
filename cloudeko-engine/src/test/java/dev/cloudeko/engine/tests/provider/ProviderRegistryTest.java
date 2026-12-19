package dev.cloudeko.engine.tests.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.engine.provider.impl.ProviderRegistryImpl;
import dev.cloudeko.engine.provider.internal.ProviderRegistry;
import dev.cloudeko.engine.tests.engine.FakeProvider;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class ProviderRegistryTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final List<String> calls = new ArrayList<>();

  @Test
  void mapsEachSectionToItsProviderAndSchema(Vertx vertx) throws TimeoutException {
    FakeProvider files = new FakeProvider("files", calls);
    FakeProvider secrets = new FakeProvider("secrets", calls);
    ProviderRegistry registry = new ProviderRegistryImpl(List.of(files, secrets));

    registry.connect().await(TIMEOUT);

    assertThat(registry.getSchemas()).containsOnlyKeys("files", "secrets");
    assertThat(registry.getProvider("files")).isSameAs(files);
    assertThat(registry.getProvider("secrets")).isSameAs(secrets);
    assertThat(registry.getSchema("secrets").sensitive()).containsExactly("value");
  }

  @Test
  void hasNoSectionWithoutProviders(Vertx vertx) throws TimeoutException {
    ProviderRegistry registry = new ProviderRegistryImpl(List.of());

    registry.connect().await(TIMEOUT);

    assertThat(registry.getSchemas()).isEmpty();
  }

  @Test
  void failsOnASectionWithoutAProvider(Vertx vertx) throws TimeoutException {
    ProviderRegistry registry = new ProviderRegistryImpl(List.of(new FakeProvider("files", calls)));
    registry.connect().await(TIMEOUT);

    assertThat(catchThrowable(() -> registry.getProvider("workloads"))).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("No provider owns the section workloads.");
    assertThat(catchThrowable(() -> registry.getSchema("workloads"))).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("No provider owns the section workloads.");
  }

  @Test
  void failsOnTwoProvidersOfASection(Vertx vertx) {
    ProviderRegistry registry = new ProviderRegistryImpl(List.of(new FakeProvider("files", calls), new FakeProvider(
        "files", calls)));

    assertThat(catchThrowable(() -> registry.connect().await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessage("Two providers own the section files.");
  }
}
