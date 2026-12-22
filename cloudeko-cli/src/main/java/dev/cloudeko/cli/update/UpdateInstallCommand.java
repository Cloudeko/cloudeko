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

@CommandDefinition(name = "install", description = "Plans and applies installing a package version: PACKAGE VERSION.", generateHelp = true)
public final class UpdateInstallCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Option(name = "env", required = true, description = "The environment, one of the environments in cloudeko.yaml.")
  String environment;

  @Argument(index = "0", required = true, paramLabel = "PACKAGE", description = "A package from updates.packages in cloudeko.yaml")
  String name;

  @Argument(index = "1", required = true, paramLabel = "VERSION", description = "A version of the package from the update feed")
  String version;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      Environment installed = connection.getApplication().environment(environment)
          .progressHandler(cloudeko.newProgressPrinter(invocation, connection));
      Plan plan = connection.await(installed.plan().install(name, version).update());
      connection.await(installed.apply(plan));
      return CommandResult.SUCCESS;
    });
  }
}
