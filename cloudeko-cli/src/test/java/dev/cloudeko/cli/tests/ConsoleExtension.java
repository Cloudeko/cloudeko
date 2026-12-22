package dev.cloudeko.cli.tests;

import org.aesh.command.invocation.CommandInvocation;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;

public final class ConsoleExtension implements ParameterResolver {

  @Override
  public boolean supportsParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
    return parameterContext.getParameter().getType() == Console.class || parameterContext.getParameter()
        .getType() == CommandInvocation.class;
  }

  @Override
  public Object resolveParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
    Console console = extensionContext.getStore(ExtensionContext.Namespace.create(ConsoleExtension.class))
        .computeIfAbsent(Console.class, _ -> new Console(), Console.class);
    return parameterContext.getParameter().getType() == Console.class ? console : new TestInvocation();
  }
}
