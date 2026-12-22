package dev.cloudeko.cli.service;

import dev.cloudeko.cli.Cloudeko;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.Argument;
import org.aesh.command.option.Option;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "delete", description = "Deletes the value of a secret.", generateHelp = true)
public final class SecretDeleteCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Option(name = "env", required = true, description = "The environment, one of the environments in cloudeko.yaml.")
  String environment;

  @Argument(required = true, description = "The secret, one of the secrets in cloudeko.yaml.")
  String name;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      connection.await(connection.getApplication().environment(environment).secret(name).delete());
      invocation.println("Deleted the secret " + name + ".");
      return CommandResult.SUCCESS;
    });
  }
}
