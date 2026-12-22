package dev.cloudeko.cli.update;

import dev.cloudeko.cli.Cloudeko;
import dev.cloudeko.cli.output.TablePrinter;
import dev.cloudeko.update.Package;
import dev.cloudeko.update.PackageVersion;
import java.util.Arrays;
import java.util.List;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.Option;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "list", description = "Prints each version in the update feed that is newer than the installed one, with its notes.", generateHelp = true)
public final class UpdateListCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Option(name = "env", required = true, description = "The environment, one of the environments in cloudeko.yaml.")
  String environment;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      List<Package> packages = connection.await(connection.getApplication().environment(environment).updates());
      TablePrinter table = new TablePrinter(invocation, List.of("PACKAGE", "UPDATE", "NOTES"));
      for (Package listed : packages) {
        String installed = listed.getInstalled() == null ? "" : listed.getInstalled() + " -> ";
        for (PackageVersion version : listed.findNewerVersions()) {
          table.addRow(Arrays.asList(listed.getName(), installed + version.getVersion(), version.getNotes()));
        }
      }
      table.print();
      return CommandResult.SUCCESS;
    });
  }
}
