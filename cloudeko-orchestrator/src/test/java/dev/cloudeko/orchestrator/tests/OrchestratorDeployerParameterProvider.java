package dev.cloudeko.orchestrator.tests;

import dev.cloudeko.common.testing.SharedVertx;
import io.vertx.junit5.ParameterClosingConsumer;
import io.vertx.junit5.VertxExtensionParameterProvider;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;

public final class OrchestratorDeployerParameterProvider implements VertxExtensionParameterProvider<OrchestratorDeployer> {

  @Override
  public Class<OrchestratorDeployer> type() {
    return OrchestratorDeployer.class;
  }

  @Override
  public String key() {
    return "cloudeko.orchestrators";
  }

  @Override
  public OrchestratorDeployer newInstance(ExtensionContext extensionContext, ParameterContext parameterContext) {
    return new OrchestratorDeployer(
        extensionContext.getStore(ExtensionContext.Namespace.GLOBAL).computeIfAbsent(SharedVertx.KEY,
            _ -> new SharedVertx(), SharedVertx.class).get());
  }

  @Override
  public ParameterClosingConsumer<OrchestratorDeployer> parameterClosingConsumer() {
    return _ -> {
    };
  }
}
