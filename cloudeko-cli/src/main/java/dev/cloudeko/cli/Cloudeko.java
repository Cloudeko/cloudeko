package dev.cloudeko.cli;

import dev.cloudeko.cli.app.ApplyCommand;
import dev.cloudeko.cli.app.BuildCommand;
import dev.cloudeko.cli.app.DestroyCommand;
import dev.cloudeko.cli.app.DevCommand;
import dev.cloudeko.cli.app.EnvironmentsCommand;
import dev.cloudeko.cli.app.LockCommand;
import dev.cloudeko.cli.app.PlanCommand;
import dev.cloudeko.cli.app.ValidateCommand;
import dev.cloudeko.cli.output.ProgressPrinter;
import dev.cloudeko.cli.output.TextStyle;
import dev.cloudeko.cli.service.LogsCommand;
import dev.cloudeko.cli.service.RestartCommand;
import dev.cloudeko.cli.service.SecretCommand;
import dev.cloudeko.cli.service.ServeCommand;
import dev.cloudeko.cli.service.StartCommand;
import dev.cloudeko.cli.service.StatusCommand;
import dev.cloudeko.cli.service.StopCommand;
import dev.cloudeko.cli.update.UpdateCommand;
import dev.cloudeko.orchestrator.OrchestratorOptions;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.function.Function;
import org.aesh.AeshRuntimeRunner;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.HelpColorScheme;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.metadata.MetadataProviderRegistry;
import org.aesh.command.option.Option;

@CommandDefinition(name = "cloudeko", description = "Plans and applies an application made of services on this machine.", generateHelp = true, groupCommands = {
    ValidateCommand.class, EnvironmentsCommand.class, PlanCommand.class, ApplyCommand.class, DevCommand.class,
    LockCommand.class, BuildCommand.class, DestroyCommand.class, SecretCommand.class, ServeCommand.class,
    UpdateCommand.class, StartCommand.class, StopCommand.class, RestartCommand.class, LogsCommand.class,
    StatusCommand.class })
public final class Cloudeko extends CommandGroup {

  private static final Duration HEARTBEAT = Duration.ofSeconds(10);

  @Option(name = "project", inherited = true, description = "The folder of cloudeko.yaml.")
  String projectFolder;

  @Option(name = "data", inherited = true, description = "The folder for the state, the secrets, and the files that the application writes.")
  String dataFolder;

  @Option(name = "runtime", inherited = true, description = "The folder for the sockets and the other runtime files, at a path short enough for a Unix domain socket.")
  String runtimeFolder;

  @Option(name = "supervisor-socket", inherited = true, description = "The socket of cloudeko-supervisor.")
  String supervisorSocket;

  @Option(name = "artifacts-socket", inherited = true, description = "The socket of cloudeko-artifacts.")
  String artifactsSocket;

  @Option(name = "kms-socket", inherited = true, description = "The socket of cloudeko-kms.")
  String kmsSocket;

  @Option(name = "distribution", inherited = true, description = "The folder of the launchers and binaries, which cloudeko build copies into a bundle.")
  String distribution;

  private ProgressPrinter printer;

  public int run(String[] arguments) {
    MetadataProviderRegistry.useOnly(new CommandMetadata());
    AeshRuntimeRunner runner = AeshRuntimeRunner.builder().lazyStartup(false);
    if (!AeshRuntimeRunner.resolveAnsiColors(AeshRuntimeRunner.AnsiMode.AUTO, () -> System.console() != null && System
        .console().isTerminal(), System::getenv)) {
      runner.helpColorScheme(HelpColorScheme.plain());
    }
    return runner.command(this).args(arguments).execute().getExitCode();
  }

  public CommandResult connect(Function<OrchestratorConnection, CommandResult> command) {
    return connect(null, command);
  }

  public CommandResult connect(String bundle, Function<OrchestratorConnection, CommandResult> command) {
    Throwable failure;
    try (OrchestratorConnection connection = new OrchestratorConnection(getOrchestratorOptions(), bundle)) {
      return command.apply(connection);
    } catch (CompletionException e) {
      failure = e.getCause();
    } catch (RuntimeException e) {
      failure = e;
    }
    if (printer == null || !printer.hasPrinted(failure)) {
      System.err.println(failure.getMessage());
    }
    return CommandResult.FAILURE;
  }

  public TextStyle getStyle() {
    return new TextStyle(System.getenv("NO_COLOR") == null && System.console() != null && System.console()
        .isTerminal());
  }

  public ProgressPrinter newProgressPrinter(CommandInvocation invocation, OrchestratorConnection connection) {
    printer = new ProgressPrinter(invocation, connection.getVertx(), HEARTBEAT, getStyle());
    return printer;
  }

  public String getDistribution() {
    return distribution;
  }

  public String getProjectFolder() {
    return projectFolder;
  }

  public List<String> getArguments() {
    return List.of("--project", projectFolder, "--data", dataFolder, "--runtime", runtimeFolder, "--supervisor-socket",
        supervisorSocket, "--artifacts-socket", artifactsSocket, "--kms-socket", kmsSocket, "--distribution",
        distribution);
  }

  public String getRuntimeFolder() {
    return runtimeFolder;
  }

  public String getSupervisorSocket() {
    return supervisorSocket;
  }

  private OrchestratorOptions getOrchestratorOptions() {
    if (projectFolder == null) {
      throw new IllegalArgumentException("The command line has no --project, the folder of cloudeko.yaml.");
    }
    if (dataFolder == null) {
      throw new IllegalArgumentException("The command line has no --data, the folder of the state.");
    }
    if (runtimeFolder == null) {
      throw new IllegalArgumentException("The command line has no --runtime, the folder of the sockets.");
    }
    if (supervisorSocket == null) {
      throw new IllegalArgumentException("The command line has no --supervisor-socket.");
    }
    if (artifactsSocket == null) {
      throw new IllegalArgumentException("The command line has no --artifacts-socket.");
    }
    if (kmsSocket == null) {
      throw new IllegalArgumentException("The command line has no --kms-socket.");
    }
    return new OrchestratorOptions().setProjectFolder(projectFolder)
        .setDataFolder(dataFolder)
        .setRuntimeFolder(runtimeFolder)
        .setSupervisorSocket(supervisorSocket)
        .setArtifactsSocket(artifactsSocket)
        .setKmsSocket(kmsSocket);
  }
}
