package dev.cloudeko.cli.service;

import dev.cloudeko.cli.Cloudeko;
import dev.cloudeko.cli.output.TablePrinter;
import dev.cloudeko.orchestrator.Workload;
import dev.cloudeko.runtime.workload.WorkloadStatus;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.Option;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "status", description = "Prints each workload of an environment with its state, process ID, and restart count.", generateHelp = true)
public final class StatusCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Option(name = "env", required = true, description = "The environment, one of the environments in cloudeko.yaml.")
  String environment;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      List<Workload> workloads = connection.await(connection.getApplication().environment(environment).workloads());
      TablePrinter table = new TablePrinter(invocation, List.of("WORKLOAD", "STATE", "PID", "RESTARTS"));
      for (Workload workload : workloads) {
        WorkloadStatus status = connection.await(workload.status());
        table.addRow(Arrays.asList(workload.getName(), status.getState().name().toLowerCase(Locale.ROOT), status
            .getPid() == null ? null : status.getPid().toString(), String.valueOf(status.getRestarts())));
      }
      table.print();
      return CommandResult.SUCCESS;
    });
  }
}
