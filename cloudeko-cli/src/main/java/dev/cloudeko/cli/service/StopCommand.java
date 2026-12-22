package dev.cloudeko.cli.service;

import dev.cloudeko.cli.Cloudeko;
import dev.cloudeko.orchestrator.Environment;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.Argument;
import org.aesh.command.option.Option;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "stop", description = "Stops the process of a workload, or of every workload in the environment, and keeps the state.", generateHelp = true)
public final class StopCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Option(name = "env", required = true, description = "The environment, one of the environments in cloudeko.yaml.")
  String environment;

  @Argument(description = "The workload, one of the workloads in cloudeko.yaml. Without it, every workload in the environment's state.")
  String workload;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      Environment stopped = connection.getApplication().environment(environment);
      if (workload == null) {
        connection.await(stopped.stop());
        invocation.println("Stopped every workload of " + environment + ".");
      } else {
        connection.await(stopped.workload(workload).stop());
        invocation.println("Stopped the workload " + workload + ".");
      }
      return CommandResult.SUCCESS;
    });
  }
}
