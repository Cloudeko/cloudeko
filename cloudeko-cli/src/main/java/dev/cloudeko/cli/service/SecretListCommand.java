package dev.cloudeko.cli.service;

import dev.cloudeko.cli.Cloudeko;
import dev.cloudeko.cli.output.TablePrinter;
import java.util.List;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.Option;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "list", description = "Lists the secrets of an environment that have a value.", generateHelp = true)
public final class SecretListCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Option(name = "env", required = true, description = "The environment, one of the environments in cloudeko.yaml.")
  String environment;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      TablePrinter table = new TablePrinter(invocation, List.of("SECRET"));
      connection.await(connection.getApplication().environment(environment).secrets()).forEach(name -> table.addRow(
          List.of(name)));
      table.print();
      return CommandResult.SUCCESS;
    });
  }
}
