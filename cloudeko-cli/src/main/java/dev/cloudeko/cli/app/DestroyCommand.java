package dev.cloudeko.cli.app;

import dev.cloudeko.cli.Cloudeko;
import dev.cloudeko.orchestrator.Environment;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.Option;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "destroy", description = "Plans to delete every resource in an environment, prints the plan, then applies it. Then it deletes the environment's folder in the data folder, with its state and its secrets.", generateHelp = true)
public final class DestroyCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Option(name = "env", required = true, description = "The environment, one of the environments in cloudeko.yaml.")
  String environment;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      Environment destroyed = connection.getApplication().environment(environment)
          .progressHandler(cloudeko.newProgressPrinter(invocation, connection));
      connection.await(destroyed.apply(connection.await(destroyed.plan().destroy())));
      return CommandResult.SUCCESS;
    });
  }
}
