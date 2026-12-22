package dev.cloudeko.cli.app;

import dev.cloudeko.cli.Cloudeko;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.Plan;
import io.vertx.core.Future;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.Option;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "apply", description = "Plans an environment, prints the plan, then applies it. In a bundle, it installs a new bundle first when one is given. When the new bundle has other binaries, it stages them in bin.next, stops the workloads of every environment, and ends: the launcher restarts the services with them and applies.", generateHelp = true)
public final class ApplyCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Option(name = "env", required = true, description = "The environment to plan and apply, one of the environments in cloudeko.yaml.")
  String environment;

  @Option(name = "bundle", description = "The folder of a new bundle. Before the plan, its files replace those of the installed bundle, except data/.")
  String bundle;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(bundle, connection -> {
      if (connection.isStaged()) {
        connection.await(Future.all(connection.getApplication().environments().stream().map(Environment::stop)
            .toList()));
        invocation.println("Staged the binaries of " + bundle + " in bin.next, and stopped the workloads of every "
            + "environment. The launcher restarts the services with them, then applies.");
        return CommandResult.SUCCESS;
      }
      Environment applied = connection.getApplication().environment(environment)
          .progressHandler(cloudeko.newProgressPrinter(invocation, connection));
      Plan plan = connection.await(applied.plan().update());
      if (!plan.isEmpty()) {
        connection.await(applied.apply(plan));
      }
      return CommandResult.SUCCESS;
    });
  }
}
