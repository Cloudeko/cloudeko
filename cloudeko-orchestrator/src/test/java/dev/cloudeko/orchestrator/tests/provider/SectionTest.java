package dev.cloudeko.orchestrator.tests.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.resource.Artifact;
import dev.cloudeko.orchestrator.provider.ProviderRegistry;
import dev.cloudeko.orchestrator.provider.ProviderRegistryImpl;
import dev.cloudeko.orchestrator.provider.Section;
import dev.cloudeko.runtime.ResourceType;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeKeyReader;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(VertxExtension.class)
class SectionTest {

  private final List<ResourceType<?, ?, ?>> types = List.of(new ArtifactType(), new BuildType(), new SecretType(),
      new WorkloadType());

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private ResourceType<?, ?, ?> type(String section) {
    return types.stream().filter(type -> type.getSection().equals(section)).findFirst().orElseThrow();
  }

  private Section section(String section) throws TimeoutException {
    ProviderRegistry registry = new ProviderRegistryImpl(List.of(new FakeProvider(type(section), new ArrayList<>())));
    registry.connect().await(TIMEOUT);
    return registry.getSection(section);
  }

  static Stream<Arguments> attributes() {
    return Stream.of(Arguments.of("artifacts", new JsonObject().put("dir", "/artifacts/java").put("digest", "sha256:a")),
        Arguments.of("builds", new JsonObject().put("dir", "/builds/web").put("key", "sha256:k").put("digest",
            "sha256:b")),
        Arguments.of("secrets", new JsonObject().put("value", "hunter2")),
        Arguments.of("workloads", new JsonObject().put("data", "/data/web")
            .put("pid", 7)
            .put("exit", 0)
            .put("stop", "10s")));
  }

  @ParameterizedTest
  @MethodSource("attributes")
  void keepsTheAttributesOfEachSectionThroughJson(String section, JsonObject attributes) {
    ResourceType<?, ?, ?> type = type(section);

    assertThat(type.getSection()).isEqualTo(section);
    assertThat(roundTrip(type, attributes)).isEqualTo(attributes);
  }

  @ParameterizedTest
  @ValueSource(strings = { "artifacts", "builds", "secrets", "workloads" })
  void keepsNoAttributeThatIsMissing(String section) {
    assertThat(roundTrip(type(section), new JsonObject()).isEmpty()).isTrue();
  }

  @Test
  void failsToSpecifyAResourceThatItsSectionDoesNotHold() throws TimeoutException {
    Section workloads = section("workloads");

    assertThat(catchThrowable(() -> workloads.specify(new Artifact("java"), new FakeKeyReader())))
        .isInstanceOf(ProjectException.class)
        .hasMessage("artifacts.java is not a resource of the section workloads.");
  }

  private <A> JsonObject roundTrip(ResourceType<?, ?, A> type, JsonObject attributes) {
    return type.toJson(type.attributesFromJson(attributes));
  }

  @Test
  void marksOnlyTheValueOfASecretSensitive() {
    assertThat(type("secrets").getSensitive()).containsExactly("value");
    assertThat(type("workloads").getSensitive()).isEmpty();
    assertThat(type("artifacts").getSensitive()).isEmpty();
  }

  @Test
  void stripsTheSensitiveAttributesOfACopy() throws TimeoutException {
    JsonObject attributes = new JsonObject().put("value", "hunter2");

    JsonObject stripped = section("secrets").strip(attributes);

    assertThat(stripped.isEmpty()).isTrue();
    assertThat(attributes.getString("value")).isEqualTo("hunter2");
  }

  @Test
  void leavesAttributesThatAreNotSensitive() throws TimeoutException {
    Section workloads = section("workloads");
    JsonObject attributes = new JsonObject().put("pid", 7);

    assertThat(workloads.strip(attributes)).isEqualTo(attributes);
    assertThat(section("secrets").strip(new JsonObject()).isEmpty()).isTrue();
  }
}
