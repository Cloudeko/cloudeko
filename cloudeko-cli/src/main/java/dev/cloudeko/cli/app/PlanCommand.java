package dev.cloudeko.cli.app;

import dev.cloudeko.cli.Cloudeko;
import dev.cloudeko.orchestrator.Environment;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.Option;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "plan", description = "Prints what apply would change in an environment, and the keys that cause each change.", generateHelp = true)
public final class PlanCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Option(name = "env", required = true, description = "The environment, one of the environments in cloudeko.yaml.")
  String environment;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      Environment planned = connection.getApplication().environment(environment)
          .progressHandler(cloudeko.newProgressPrinter(invocation, connection));
      connection.await(planned.plan().update());
      return CommandResult.SUCCESS;
    });
  }
}
