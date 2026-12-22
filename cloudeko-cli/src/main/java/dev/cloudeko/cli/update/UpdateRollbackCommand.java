package dev.cloudeko.cli.update;

import dev.cloudeko.cli.Cloudeko;

import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.Plan;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.Argument;
import org.aesh.command.option.Option;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "rollback", description = "Plans and applies installing the package version before the installed one: PACKAGE.", generateHelp = true)
public final class UpdateRollbackCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Option(name = "env", required = true, description = "The environment, one of the environments in cloudeko.yaml.")
  String environment;

  @Argument(required = true, paramLabel = "PACKAGE", description = "A package from updates.packages in cloudeko.yaml")
  String name;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      Environment installed = connection.getApplication().environment(environment)
          .progressHandler(cloudeko.newProgressPrinter(invocation, connection));
      Plan plan = connection.await(installed.plan().rollback(name).update());
      connection.await(installed.apply(plan));
      return CommandResult.SUCCESS;
    });
  }
}
