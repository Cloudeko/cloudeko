package dev.cloudeko.runtime.kms.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.DeleteRequest;
import dev.cloudeko.runtime.PlanRequest;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.ReadRequest;
import dev.cloudeko.runtime.ReadResponse;
import dev.cloudeko.runtime.kms.SecretSpecification;
import dev.cloudeko.runtime.kms.SecretStatus;
import dev.cloudeko.runtime.kms.impl.SecretFile;
import dev.cloudeko.runtime.kms.impl.SecretsProvider;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class SecretsProviderTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private static final ResourceAddress PASSWORD = new ResourceAddress("secrets.password");

  private static final String NO_VALUE = "secrets.password has no value. Set one with cloudeko secret set password.";

  private SecretFile file;
  private SecretsProvider provider;

  @BeforeEach
  void createProvider(Vertx vertx, ProjectFolder project, ServiceDeployment services) {
    file = new SecretFile(vertx, services.getKeys(), project.getDataFolder().toString());
    provider = new SecretsProvider(file, services.getKeys());
  }

  private PlanResponse<SecretStatus> plan(SecretStatus prior, SecretSpecification specification,
      Set<String> changedKeys) throws TimeoutException {
    return provider.plan(new PlanRequest<SecretSpecification, SecretStatus>().setAddress(PASSWORD).setPrior(prior)
        .setSpecification(specification).setChangedKeys(changedKeys)).await(TIMEOUT);
  }

  private SecretStatus apply() throws TimeoutException {
    return provider.apply(new ApplyRequest<SecretSpecification, SecretStatus>().setAddress(PASSWORD).setPrior(null)
        .setSpecification(new SecretSpecification())).map(ApplyResponse::getStatus).await(TIMEOUT);
  }

  private SecretStatus read() throws TimeoutException {
    return provider.read(new ReadRequest<SecretStatus>().setAddress(PASSWORD).setPrior(new SecretStatus())).map(
        ReadResponse::getStatus).await(TIMEOUT);
  }

  @Test
  void hasTheTypeOfTheSectionSecrets() {
    assertThat(provider.getType().getSection()).isEqualTo("secrets");
  }

  @Nested
  class Plan {

    @Test
    void plansTheCreationOfASecretWithItsValue() throws TimeoutException {
      file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

      PlanResponse<SecretStatus> change = plan(null, new SecretSpecification(), Set.of());

      assertThat(change.getAction()).isEqualTo(ChangeAction.CREATE);
      assertThat(change.getStatus().toJson()).isEqualTo(new JsonObject().put("value", "hunter2"));
    }

    @Test
    void plansNoChangeOfASecretWhoseKeysAreTheSameWithItsNewValue() throws TimeoutException {
      file.write("password", Buffer.buffer("hunter3")).await(TIMEOUT);

      PlanResponse<SecretStatus> change = plan(new SecretStatus().setValue("hunter2"), new SecretSpecification(), Set
          .of());

      assertThat(change.getAction()).isNull();
      assertThat(change.getStatus().getValue()).isEqualTo("hunter3");
    }

    @Test
    void plansAnUpdateOfItsDescription() throws TimeoutException {
      file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

      PlanResponse<SecretStatus> change = plan(new SecretStatus().setValue("hunter2"), new SecretSpecification()
          .setDescription("new"), Set.of("description"));

      assertThat(change.getAction()).isEqualTo(ChangeAction.UPDATE);
      assertThat(change.getStatus().getValue()).isEqualTo("hunter2");
    }

    @Test
    void failsOnASecretWithoutAValueNamingItAndTheCommand() {
      Throwable failure = catchThrowable(() -> plan(null, new SecretSpecification(), Set.of()));

      assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage(NO_VALUE);
    }

    @Test
    void failsOnASecretWhoseValueWasDeletedWithoutTheOldValue() throws TimeoutException {
      file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);
      file.delete("password").await(TIMEOUT);

      Throwable failure = catchThrowable(() -> plan(new SecretStatus().setValue("hunter2"), new SecretSpecification(),
          Set.of()));

      assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage(NO_VALUE);
    }

    @Test
    void failsOnASecretWhenOnlyAnotherSecretHasAValue() throws TimeoutException {
      file.write("token", Buffer.buffer("abc")).await(TIMEOUT);

      Throwable failure = catchThrowable(() -> plan(null, new SecretSpecification(), Set.of()));

      assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage(NO_VALUE);
    }
  }

  @Nested
  class Apply {

    @Test
    void appliesTheValue() throws TimeoutException {
      file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

      assertThat(apply().getValue()).isEqualTo("hunter2");
    }

    @Test
    void failsOnASecretWithoutAValue() {
      assertThat(catchThrowable(SecretsProviderTest.this::apply)).isInstanceOf(IllegalStateException.class)
          .hasMessage(NO_VALUE);
    }
  }

  @Nested
  class Read {

    @Test
    void readsTheValue() throws TimeoutException {
      file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

      assertThat(read().getValue()).isEqualTo("hunter2");
    }

    @Test
    void readsNothingOfASecretWithoutAValue() throws TimeoutException {
      assertThat(read()).isNull();
    }
  }

  @Nested
  class Delete {

    @Test
    void deletesTheValueAndKeepsTheOthers() throws TimeoutException {
      file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);
      file.write("token", Buffer.buffer("abc")).await(TIMEOUT);

      provider.delete(new DeleteRequest<SecretStatus>().setAddress(PASSWORD).setPrior(new SecretStatus().setValue(
          "hunter2"))).await(TIMEOUT);

      assertThat(read()).isNull();
      assertThat(file.getNames().await(TIMEOUT)).containsExactly("token");
    }

    @Test
    void deletesASecretWithoutAValue() throws TimeoutException {
      provider.delete(new DeleteRequest<SecretStatus>().setAddress(PASSWORD).setPrior(new SecretStatus())).await(
          TIMEOUT);

      assertThat(file.getNames().await(TIMEOUT)).isEmpty();
    }
  }
}
