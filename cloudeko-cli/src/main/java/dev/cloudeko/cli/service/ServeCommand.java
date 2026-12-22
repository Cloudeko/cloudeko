package dev.cloudeko.cli.service;

import dev.cloudeko.cli.Cloudeko;
import dev.cloudeko.cli.output.ProgressPrinter;
import dev.cloudeko.common.SocketPathLimit;
import dev.cloudeko.server.OrchestratorServer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.Option;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "serve", description = "Runs the orchestrator of every environment in the data folder under the supervisor, and serves cloudeko.v1.OrchestratorService on <RUNTIME>/cloudeko.sock over gRPC and HTTP/JSON. Each call names its environment. A second serve replaces the first.", generateHelp = true)
public final class ServeCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Option(name = "foreground", hasValue = false, description = "Serves in this process until it is stopped. The supervisor starts the service with this option.")
  boolean isForeground;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      String socket = SocketPathLimit.create().check(cloudeko.getRuntimeFolder() + "/cloudeko.sock");
      if (!isForeground) {
        if (cloudeko.getDistribution() == null) {
          throw new IllegalArgumentException("The command line has no --distribution, the folder of the binary that "
              + "the supervisor runs. The launcher sets it.");
        }
        List<String> arguments = new ArrayList<>(cloudeko.getArguments());
        arguments.addAll(List.of("serve", "--foreground"));
        connection.await(new ServiceProcess(connection.getVertx(), cloudeko.getSupervisorSocket(), socket).start(
            "cloudeko-serve", cloudeko.getDistribution(), arguments));
        invocation.println("The orchestrator of every environment serves on " + socket + ".");
        return CommandResult.SUCCESS;
      }
      ProgressPrinter printer = cloudeko.newProgressPrinter(invocation, connection);
      connection.getApplication().environments().forEach(environment -> environment.progressHandler(printer));
      connection.await(connection.getVertx().deployVerticle(OrchestratorServer.create(connection.getApplication(),
          socket)));
      invocation.println("The orchestrator of every environment serves on " + socket + ".");
      try {
        new CountDownLatch(1).await();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
      return CommandResult.SUCCESS;
    });
  }
}
