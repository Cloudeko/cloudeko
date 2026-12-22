package dev.cloudeko.cli.update;

import dev.cloudeko.cli.CommandGroup;
import org.aesh.command.CommandDefinition;

@CommandDefinition(name = "update", description = "Lists, plans, installs, or rolls back a package version from the update feed.", generateHelp = true, groupCommands = {
    UpdateListCommand.class, UpdatePlanCommand.class, UpdateInstallCommand.class, UpdateRollbackCommand.class })
public final class UpdateCommand extends CommandGroup {
}
