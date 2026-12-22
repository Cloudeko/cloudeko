package dev.cloudeko.cli.service;

import dev.cloudeko.cli.Cloudeko;
import io.vertx.core.buffer.Buffer;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.Argument;
import org.aesh.command.option.Option;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "set", description = "Sets a secret to the bytes read from the standard input, line breaks included.", generateHelp = true)
public final class SecretSetCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Option(name = "env", required = true, description = "The environment, one of the environments in cloudeko.yaml.")
  String environment;

  @Argument(required = true, description = "The secret, one of the secrets in cloudeko.yaml.")
  String name;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      byte[] value;
      try {
        value = System.in.readAllBytes();
      } catch (IOException e) {
        throw new UncheckedIOException("The standard input cannot be read: " + e.getMessage(), e);
      }
      if (value.length == 0) {
        throw new IllegalArgumentException("The standard input is empty, so it has no value for the secret " + name
            + ".");
      }
      connection.await(connection.getApplication().environment(environment).secret(name).set(Buffer.buffer(
          value)));
      invocation.println("Set the secret " + name + ".");
      return CommandResult.SUCCESS;
    });
  }
}
