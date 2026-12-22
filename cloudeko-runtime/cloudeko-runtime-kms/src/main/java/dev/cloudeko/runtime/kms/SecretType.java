package dev.cloudeko.runtime.kms;

import dev.cloudeko.model.annotation.Description;
import dev.cloudeko.model.resource.Secret;
import dev.cloudeko.runtime.KeyReader;
import dev.cloudeko.runtime.ResourceType;
import io.vertx.core.json.JsonObject;
import java.util.Set;

/**
 * The resource type of the section {@code secrets}. Its attribute {@code value} is sensitive.
 */
public final class SecretType implements ResourceType<Secret, SecretSpecification, SecretStatus> {

  @Override
  public String getSection() {
    return "secrets";
  }

  @Override
  public Class<Secret> getResourceClass() {
    return Secret.class;
  }

  @Override
  public Set<String> getSensitive() {
    return Set.of("value");
  }

  @Override
  public SecretSpecification specify(Secret secret, KeyReader reader) {
    Description description = secret.getAnnotation(Description.class);
    return new SecretSpecification().setDescription(description == null ? null
        : reader.text("description", description.text()));
  }

  @Override
  public SecretStatus attributesFromJson(JsonObject json) {
    return new SecretStatus(json);
  }

  @Override
  public JsonObject toJson(SecretStatus attributes) {
    return attributes.toJson();
  }
}
