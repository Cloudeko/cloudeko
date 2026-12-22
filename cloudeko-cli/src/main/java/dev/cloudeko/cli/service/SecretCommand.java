package dev.cloudeko.cli.service;

import dev.cloudeko.cli.CommandGroup;
import org.aesh.command.CommandDefinition;

@CommandDefinition(name = "secret", description = "Sets, deletes, and lists the secrets of the application.", generateHelp = true, groupCommands = {
    SecretSetCommand.class, SecretDeleteCommand.class, SecretListCommand.class })
public final class SecretCommand extends CommandGroup {
}
