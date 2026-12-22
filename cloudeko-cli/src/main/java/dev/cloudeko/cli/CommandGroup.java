package dev.cloudeko.cli;

import java.util.List;
import org.aesh.command.Command;
import org.aesh.command.CommandResult;
import org.aesh.command.GroupCommand;
import org.aesh.command.invocation.CommandInvocation;

public abstract class CommandGroup implements GroupCommand<CommandInvocation> {

  @Override
  public List<Command<CommandInvocation>> getCommands() {
    return List.of();
  }

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    invocation.println(invocation.getHelpInfo());
    return CommandResult.valueOf(2);
  }
}
