package dev.cloudeko.engine.tests.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.engine.provider.impl.SchemaFile;
import dev.cloudeko.engine.provider.internal.TypeSchema;
import io.vertx.core.json.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TypeSchemaTest {

  @ParameterizedTest
  @ValueSource(strings = { "artifacts", "builds", "files", "secrets", "workloads" })
  void readsTheSchemaFileOfEachSection(String section) {
    TypeSchema schema = new SchemaFile(section).read();

    assertThat(schema.section()).isEqualTo(section);
    assertThat(schema.keys().getString("type")).isEqualTo("object");
    assertThat(schema.keys().getBoolean("additionalProperties")).isFalse();
    assertThat(schema.attributes().getJsonObject("properties")).isNotNull();
  }

  @Test
  void readsTheAttributesOfEachSection() {
    assertThat(new SchemaFile("artifacts").read().attributes().getJsonObject("properties").fieldNames())
        .containsExactlyInAnyOrder("dir", "digest");
    assertThat(new SchemaFile("builds").read().attributes().getJsonObject("properties").fieldNames())
        .containsExactlyInAnyOrder("output", "digest", "sources");
    assertThat(new SchemaFile("files").read().attributes().getJsonObject("properties").fieldNames())
        .containsExactlyInAnyOrder("path", "digest");
    assertThat(new SchemaFile("secrets").read().attributes().getJsonObject("properties").fieldNames())
        .containsExactly("value");
    assertThat(new SchemaFile("workloads").read().attributes().getJsonObject("properties").fieldNames())
        .containsExactlyInAnyOrder("url", "ports", "data", "pid", "exit", "stop");
  }

  @Test
  void marksOnlyTheValueOfASecretSensitive() {
    assertThat(new SchemaFile("secrets").read().sensitive()).containsExactly("value");
    assertThat(new SchemaFile("workloads").read().sensitive()).isEmpty();
    assertThat(new SchemaFile("artifacts").read().sensitive()).isEmpty();
  }

  @Test
  void failsOnASectionWithoutASchemaFile() {
    assertThat(catchThrowable(() -> new SchemaFile("databases").read())).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The engine has no schema of the section databases.");
  }

  @Test
  void masksTheSensitiveAttributesOfACopy() {
    JsonObject attributes = new JsonObject().put("value", "hunter2");

    JsonObject masked = new SchemaFile("secrets").read().mask(attributes);

    assertThat(masked).isEqualTo(new JsonObject().put("value", "(sensitive)"));
    assertThat(attributes.getString("value")).isEqualTo("hunter2");
  }

  @Test
  void stripsTheSensitiveAttributesOfACopy() {
    JsonObject attributes = new JsonObject().put("value", "hunter2");

    JsonObject stripped = new SchemaFile("secrets").read().strip(attributes);

    assertThat(stripped.isEmpty()).isTrue();
    assertThat(attributes.getString("value")).isEqualTo("hunter2");
  }

  @Test
  void leavesAttributesThatAreNotSensitiveAndAddsNoneThatAreMissing() {
    TypeSchema workloads = new SchemaFile("workloads").read();
    JsonObject attributes = new JsonObject().put("pid", 7);

    assertThat(workloads.mask(attributes)).isEqualTo(attributes);
    assertThat(workloads.strip(attributes)).isEqualTo(attributes);
    assertThat(new SchemaFile("secrets").read().mask(new JsonObject()).isEmpty()).isTrue();
  }
}
