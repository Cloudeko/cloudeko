package dev.cloudeko.cli.update;

import dev.cloudeko.cli.Cloudeko;

import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.Argument;
import org.aesh.command.option.Option;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "plan", description = "Prints what installing a package version would change: PACKAGE VERSION.", generateHelp = true)
public final class UpdatePlanCommand implements Command<CommandInvocation> {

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
      connection.await(connection.getApplication()
          .environment(environment)
          .plan()
          .progressHandler(cloudeko.newProgressPrinter(invocation, connection))
          .install(name, version)
          .update());
      return CommandResult.SUCCESS;
    });
  }
}
