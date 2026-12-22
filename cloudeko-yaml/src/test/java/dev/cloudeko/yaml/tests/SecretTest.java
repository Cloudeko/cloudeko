package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.Description;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.ValueType;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class SecretTest {

  private Resource token(ProjectFiles files, String secrets) throws IOException, TimeoutException {
    return files.read(files.getHeader() + secrets).getResources().get(new ResourceAddress("secrets.token"));
  }

  @Test
  void readsASecretWithItsDescription(ProjectFiles files) throws IOException, TimeoutException {
    Resource token = token(files, "secrets:\n  token: {description: the token}\n");

    assertThat(token.getAnnotation(Description.class).text()).isInstanceOfSatisfying(Literal.class,
        literal -> assertThat(literal.getValue()).isEqualTo("the token"));
  }

  @Test
  void readsASecretWithoutKeys(ProjectFiles files) throws IOException, TimeoutException {
    Resource token = token(files, "secrets:\n  token: {}\n");

    assertThat(token.getAnnotations()).isEmpty();
    assertThat(token.getAttributes()).isEqualTo(Map.of("value", ValueType.TEXT));
  }

  @Test
  void failsOnADescriptionThatIsNoText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "secrets:\n  token: {description: [a]}\n")).hasMessage(files.at(
        13, 24) + "secrets.token.description must be text.");
  }

  @Test
  void failsOnAValueWrittenInTheFile(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "secrets:\n  token: {value: hunter2}\n")).hasMessage(files.at(13,
        18) + "secrets.token has an unknown key value.");
  }
}
