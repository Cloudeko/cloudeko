package dev.cloudeko.runtime.kms.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.resource.Secret;
import dev.cloudeko.model.value.VariableReference;
import dev.cloudeko.runtime.kms.SecretSpecification;
import dev.cloudeko.runtime.kms.SecretStatus;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.testing.fake.FakeKeyReader;
import io.vertx.core.json.JsonObject;
import org.junit.jupiter.api.Test;

class SecretTypeTest {

  private final SecretType type = new SecretType();

  @Test
  void ownsTheSectionSecretsWithItsValueSensitive() {
    assertThat(type.getSection()).isEqualTo("secrets");
    assertThat(type.getResourceClass()).isEqualTo(Secret.class);
    assertThat(type.getSensitive()).containsExactly("value");
  }

  @Test
  void specifiesTheDescription() {
    FakeKeyReader reader = new FakeKeyReader();

    SecretSpecification specification = type.specify(new Secret("password").setDescription("the password"), reader);

    assertThat(specification.getDescription()).isEqualTo("the password");
    assertThat(reader.getKeys()).containsExactly("description");
  }

  @Test
  void readsNoKeyWithoutADescription() {
    FakeKeyReader reader = new FakeKeyReader();

    SecretSpecification specification = type.specify(new Secret("password"), reader);

    assertThat(specification.getDescription()).isNull();
    assertThat(reader.getKeys()).isEmpty();
  }

  @Test
  void leavesAnUnknownDescriptionUnknown() {
    SecretSpecification specification = type.specify(new Secret("password").setDescription(new VariableReference(
        "description")), new FakeKeyReader());

    assertThat(specification.getDescription()).isNull();
  }

  @Test
  void readsAndWritesItsAttributesAsJson() {
    JsonObject json = new JsonObject().put("value", "hunter2");

    SecretStatus attributes = type.attributesFromJson(json);

    assertThat(attributes.getValue()).isEqualTo("hunter2");
    assertThat(type.toJson(attributes)).isEqualTo(json);
  }
}
