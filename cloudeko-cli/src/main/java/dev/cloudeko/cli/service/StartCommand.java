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

@CommandDefinition(name = "start", description = "Starts a workload, or every workload of the environment, again with the keys of the last apply, without a plan.", generateHelp = true)
public final class StartCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Option(name = "env", required = true, description = "The environment, one of the environments in cloudeko.yaml.")
  String environment;

  @Argument(description = "The workload, one of the workloads in cloudeko.yaml. Without it, every workload in the environment's state.")
  String workload;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      Environment started = connection.getApplication().environment(environment);
      if (workload == null) {
        connection.await(started.start());
        invocation.println("Started every workload of " + environment + ".");
      } else {
        connection.await(started.workload(workload).start());
        invocation.println("Started the workload " + workload + ".");
      }
      return CommandResult.SUCCESS;
    });
  }
}
