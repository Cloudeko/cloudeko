package dev.cloudeko.cli.app;

import dev.cloudeko.cli.Cloudeko;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "validate", description = "Checks cloudeko.yaml and the values of each environment, for every target.", generateHelp = true)
public final class ValidateCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      connection.await(connection.getApplication().validate());
      invocation.println("cloudeko.yaml is valid for every target and environment.");
      return CommandResult.SUCCESS;
    });
  }
}
