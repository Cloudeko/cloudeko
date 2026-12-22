package dev.cloudeko.cli.service;

import dev.cloudeko.cli.Cloudeko;
import dev.cloudeko.cli.output.LogTail;
import dev.cloudeko.orchestrator.WorkloadLogging;
import dev.cloudeko.orchestrator.WorkloadOutput;
import dev.cloudeko.runtime.workload.LogLine;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.streams.ReadStream;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.Argument;
import org.aesh.command.option.Option;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "logs", description = "Prints the lines a workload wrote, from the supervisor.", generateHelp = true)
public final class LogsCommand implements Command<CommandInvocation> {

  private static final int LINES = 100;

  @ParentCommand
  Cloudeko cloudeko;

  @Option(name = "env", required = true, description = "The environment, one of the environments in cloudeko.yaml.")
  String environment;

  @Argument(required = true, description = "The workload, one of the workloads in cloudeko.yaml.")
  String workload;

  @Option(name = "stdout", hasValue = false, exclusiveWith = "stderr", description = "Prints only what the workload wrote to standard output.")
  boolean isStandardOutput;

  @Option(name = "stderr", hasValue = false, exclusiveWith = "stdout", description = "Prints only what the workload wrote to standard error.")
  boolean isStandardError;

  @Option(name = "follow", shortName = 'f', hasValue = false, description = "Prints each line the workload writes next, until Ctrl+C or the end of its process.")
  boolean isFollowed;

  @Option(name = "lines", shortName = 'n', description = "The number of last lines to print. With --follow, they come before the new lines. Default: 100, or 0 with --follow.")
  Integer lines;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      WorkloadLogging logging = connection.getApplication().environment(environment).workload(workload).logging();
      WorkloadOutput output = isStandardOutput ? logging.stdout() : isStandardError ? logging.stderr() : logging;
      if (isFollowed) {
        connection.await(new LogTail(output).follow(lines == null ? 0 : lines, line -> invocation.println(line
            .getText())).compose(this::await));
      } else {
        connection.await(output.last(lines == null ? LINES : lines)).forEach(line -> invocation.println(line
            .getText()));
      }
      return CommandResult.SUCCESS;
    });
  }

  private Future<Void> await(ReadStream<LogLine> stream) {
    Promise<Void> ended = Promise.promise();
    stream.exceptionHandler(ended::tryFail).endHandler(_ -> ended.tryComplete()).resume();
    return ended.future();
  }
}
