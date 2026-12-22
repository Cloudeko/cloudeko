package dev.cloudeko.cli.app;

import dev.cloudeko.cli.Cloudeko;
import dev.cloudeko.cli.output.TablePrinter;
import dev.cloudeko.orchestrator.Environment;
import java.util.List;
import java.util.Locale;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "environments", description = "Prints each environment of cloudeko.yaml with its mode and its target on this machine.", generateHelp = true)
public final class EnvironmentsCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      TablePrinter table = new TablePrinter(invocation, List.of("ENVIRONMENT", "MODE", "TARGET"));
      for (Environment environment : connection.getApplication().environments()) {
        table.addRow(List.of(environment.getName(), environment.getMode().name().toLowerCase(Locale.ROOT),
            environment.getTarget().toString()));
      }
      table.print();
      return CommandResult.SUCCESS;
    });
  }
}
