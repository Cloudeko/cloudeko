package dev.cloudeko.orchestrator.tests.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.orchestrator.provider.ProviderRegistry;
import dev.cloudeko.orchestrator.provider.ProviderRegistryImpl;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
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
  private final FakeProvider fakeArtifacts = new FakeProvider(new ArtifactType(), calls);
  private final FakeProvider fakeSecrets = new FakeProvider(new SecretType(), calls);

  @Test
  void mapsEachSectionToItsProviderAndType() throws TimeoutException {
    ProviderRegistry registry = new ProviderRegistryImpl(List.of(fakeArtifacts, fakeSecrets));

    registry.connect().await(TIMEOUT);

    assertThat(registry.getSections()).containsOnlyKeys("artifacts", "secrets");
    assertThat(registry.getSection("artifacts").getProvider()).isSameAs(fakeArtifacts);
    assertThat(registry.getSection("secrets").getProvider()).isSameAs(fakeSecrets);
    assertThat(registry.getSection("secrets").getSensitive()).containsExactly("value");
  }

  @Test
  void hasNoSectionWithoutProviders() throws TimeoutException {
    ProviderRegistry registry = new ProviderRegistryImpl(List.of());

    registry.connect().await(TIMEOUT);

    assertThat(registry.getSections()).isEmpty();
  }

  @Test
  void hasNoSectionBeforeItConnects() {
    assertThat(new ProviderRegistryImpl(List.of(fakeArtifacts)).getSections()).isEmpty();
  }

  @Test
  void failsOnASectionWithoutAProvider() throws TimeoutException {
    ProviderRegistry registry = new ProviderRegistryImpl(List.of(fakeArtifacts));
    registry.connect().await(TIMEOUT);

    assertThat(catchThrowable(() -> registry.getSection("workloads"))).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("No provider owns the section workloads.");
  }

  @Test
  void failsOnTwoProvidersOfASection() {
    ProviderRegistry registry = new ProviderRegistryImpl(List.of(fakeArtifacts, new FakeProvider(new ArtifactType(), calls)));

    assertThat(catchThrowable(() -> registry.connect().await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessage("Two providers own the section artifacts.");
  }
}
