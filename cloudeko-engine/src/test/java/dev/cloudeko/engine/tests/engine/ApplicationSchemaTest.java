package dev.cloudeko.engine.tests.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.vertx.core.json.JsonObject;
import io.vertx.json.schema.Draft;
import io.vertx.json.schema.JsonSchema;
import io.vertx.json.schema.JsonSchemaOptions;
import io.vertx.json.schema.OutputUnit;
import io.vertx.json.schema.Validator;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.snakeyaml.engine.v2.api.Load;
import org.snakeyaml.engine.v2.api.LoadSettings;

class ApplicationSchemaTest extends EngineTest {

  private JsonObject schema;
  private Validator validator;

  @BeforeEach
  void readSchema() throws TimeoutException {
    schema = deploy().getSchema();
    validator = Validator.create(JsonSchema.of(schema), new JsonSchemaOptions().setDraft(Draft.DRAFT202012)
        .setBaseUri("https://cloudeko.dev/"));
  }

  @SuppressWarnings("unchecked")
  private OutputUnit validate() throws IOException {
    Object yaml = new Load(LoadSettings.builder().build()).loadFromString(Files.readString(project.resolve(
        "cloudeko.yaml")));
    return validator.validate(new JsonObject((Map<String, Object>) yaml));
  }

  @Test
  void acceptsTheWeatherExample() throws IOException {
    assertThat(validate().getValid()).isTrue();
  }

  @Test
  void hasTheEngineSectionsAndOneForEachProvider() {
    assertThat(schema.getJsonObject("properties").fieldNames()).containsExactlyInAnyOrder("name", "version", "labels",
        "targets", "environments", "variables", "artifacts", "builds", "files", "secrets", "workloads");
    assertThat(schema.getJsonArray("required")).containsExactly("name", "version", "labels", "targets",
        "environments");
  }

  @Test
  void letsEachKeyBeASelectAndAResourceBeCompatibleWithTargets() {
    JsonObject run = schema.getJsonObject("properties").getJsonObject("workloads").getJsonObject(
        "additionalProperties").getJsonObject("properties");

    assertThat(run.getJsonObject("run").getJsonArray("oneOf")).hasSize(2);
    assertThat(run.getJsonObject("compatible_with").getString("$ref")).isEqualTo("#/$defs/selector");
  }

  @Test
  void rejectsASectionThatNoProviderOwns() throws IOException {
    append("cloudeko.yaml", "databases:\n  favourites: {}\n");

    assertThat(validate().getValid()).isFalse();
  }

  @Test
  void rejectsAKeyThatItsSectionDoesNotHave() throws IOException {
    edit("cloudeko.yaml", "    strip: 1\n", "    strip: 1\n    mirror: here\n");

    assertThat(validate().getValid()).isFalse();
  }

  @Test
  void rejectsASelectWithoutValues() throws IOException {
    edit("cloudeko.yaml", "    strip: 1\n", "    strip: {select: []}\n");

    assertThat(validate().getValid()).isFalse();
  }

  @Test
  void acceptsASelectOfAKey() throws IOException {
    edit("cloudeko.yaml", "    strip: 1\n", "    strip: {select: [{when: {os: windows}, value: 0}, {default: 1}]}\n");

    assertThat(validate().getValid()).isTrue();
  }

  @Test
  void rejectsAnEnvironmentWithoutValues() throws IOException {
    edit("cloudeko.yaml", "values: dev.vars.yaml", "values: null");

    assertThat(validate().getValid()).isFalse();
  }
}
