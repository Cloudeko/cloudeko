package dev.cloudeko.common.testing;

import io.vertx.junit5.ParameterClosingConsumer;
import io.vertx.junit5.VertxExtensionParameterProvider;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolutionException;

public final class ServiceDeploymentParameterProvider implements VertxExtensionParameterProvider<ServiceDeployment> {

  private static final Duration START_TIMEOUT = Duration.ofMinutes(5);
  private static final Duration CLOSE_TIMEOUT = Duration.ofSeconds(60);

  @Override
  public Class<ServiceDeployment> type() {
    return ServiceDeployment.class;
  }

  @Override
  public String key() {
    return "cloudeko.services";
  }

  @Override
  public ServiceDeployment newInstance(ExtensionContext extensionContext, ParameterContext parameterContext) {
    String kind = property("cloudeko.services");
    Path folder;
    try {
      folder = Files.createTempDirectory("cloudeko-services").toRealPath();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    ServiceDeployment services = switch (kind) {
      case "java" -> new JavaDeployment(folder);
      case "native" -> new NativeDeployment(Path.of(property("cloudeko.services.downloads")), Map.of("supervisor",
          property("cloudeko.services.supervisor.version"), "artifacts", property("cloudeko.services.artifacts.version"), "kms",
          property(
              "cloudeko.services.kms.version")),
          folder);
      default -> throw new ParameterResolutionException("The system property cloudeko.services is " + kind
          + ", which is neither java nor native.");
    };
    try {
      services.start().await(START_TIMEOUT);
    } catch (TimeoutException | RuntimeException e) {
      services.close().toCompletionStage().toCompletableFuture().join();
      throw new ParameterResolutionException("The services did not start: " + e.getMessage(), e);
    }
    return services;
  }

  @Override
  public ParameterClosingConsumer<ServiceDeployment> parameterClosingConsumer() {
    return services -> services.close().await(CLOSE_TIMEOUT);
  }

  private String property(String name) {
    String value = System.getProperty(name);
    if (value == null) {
      throw new ParameterResolutionException("The system property " + name + " is not set.");
    }
    return value;
  }
}
