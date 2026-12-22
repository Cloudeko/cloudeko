package dev.cloudeko.cli.app;

import dev.cloudeko.cli.Cloudeko;
import dev.cloudeko.model.EnvironmentMode;
import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.Target;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundlePipeline;
import java.nio.file.Path;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.Option;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "build", description = "Applies the builds and artifacts of a live environment. Then it writes the application's bundle for this machine's target, as a folder and an archive, with this distribution's launchers and binaries.", generateHelp = true)
public final class BuildCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Option(name = "target", required = true, description = "The target, such as linux-x64: the values of one target in cloudeko.yaml, joined by -.")
  String target;

  @Option(name = "output", required = true, description = "The folder to write the bundle's folder and archive to.")
  String output;

  @Option(name = "env", defaultValue = "dev", description = "The live environment whose builds run. Default: dev.")
  String environment;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      String distribution = cloudeko.getDistribution();
      if (distribution == null) {
        throw new IllegalArgumentException("The command line has no --distribution, the folder of the launchers and "
            + "binaries that a bundle runs with. The launcher sets it.");
      }
      Application application = connection.getApplication();
      Target built = application.getTargets()
          .stream()
          .filter(candidate -> candidate.getName().equals(target))
          .findFirst()
          .orElseThrow(() -> new IllegalArgumentException("The project has no target " + target + "."));
      Environment live = application.environment(environment)
          .progressHandler(cloudeko.newProgressPrinter(invocation, connection));
      Target machine = live.getTarget();
      machine.getLabels().remove("env");
      if (live.getMode() != EnvironmentMode.LIVE) {
        throw new IllegalArgumentException("cloudeko build runs the builds of a live environment, and " + environment
            + " is immutable.");
      }
      if (!built.equals(machine)) {
        throw new IllegalArgumentException("cloudeko build makes a bundle for the target of this machine, " + machine
            + ", and was asked for " + built + ".");
      }
      String folder = Path.of(output, application.getName() + "-" + application.getVersion() + "-" + target)
          .toAbsolutePath()
          .normalize()
          .toString();
      BundleContext context = BundleContext.create(connection.getVertx(), connection.getProject(), live, built,
          distribution, folder);
      Plan plan = connection.await(context.plan());
      connection.await(live.apply(plan));
      connection.await(BundlePipeline.create(connection.getVertx()).run(context));
      invocation.println("Built the bundle " + folder + ".");
      return CommandResult.SUCCESS;
    });
  }
}
