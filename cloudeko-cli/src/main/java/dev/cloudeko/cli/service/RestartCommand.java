package dev.cloudeko.cli.service;

import dev.cloudeko.cli.Cloudeko;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.Argument;
import org.aesh.command.option.Option;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "restart", description = "Stops a workload's process, then starts it again with the keys of the last apply, without a plan.", generateHelp = true)
public final class RestartCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Option(name = "env", required = true, description = "The environment, one of the environments in cloudeko.yaml.")
  String environment;

  @Argument(required = true, description = "The workload, one of the workloads in cloudeko.yaml.")
  String workload;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      connection.await(connection.getApplication().environment(environment).workload(workload).restart());
      invocation.println("Restarted the workload " + workload + ".");
      return CommandResult.SUCCESS;
    });
  }
}
