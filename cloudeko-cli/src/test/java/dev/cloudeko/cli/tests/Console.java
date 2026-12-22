package dev.cloudeko.cli.tests;

import dev.cloudeko.cli.Cloudeko;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.orchestrator.OrchestratorOptions;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class Console implements AutoCloseable {

  private final ByteArrayOutputStream standardOutput = new ByteArrayOutputStream() {

    @Override
    public synchronized void write(int value) {
      super.write(value);
      notifyAll();
    }

    @Override
    public synchronized void write(byte[] bytes, int offset, int length) {
      super.write(bytes, offset, length);
      notifyAll();
    }
  };
  private final ByteArrayOutputStream standardError = new ByteArrayOutputStream();
  private final PrintStream systemOutput = System.out;
  private final PrintStream systemError = System.err;
  private final InputStream systemInput = System.in;

  public Console() {
    System.setOut(new PrintStream(standardOutput, true, StandardCharsets.UTF_8));
    System.setErr(new PrintStream(standardError, true, StandardCharsets.UTF_8));
  }

  public int run(String... arguments) {
    standardOutput.reset();
    standardError.reset();
    return new Cloudeko().run(arguments);
  }

  public int cloudeko(OrchestratorOptions options, String... arguments) {
    List<String> line = new ArrayList<>(List.of(arguments));
    line.addAll(List.of("--project", options.getProjectFolder(), "--data", options.getDataFolder(), "--runtime",
        options.getRuntimeFolder(), "--supervisor-socket", options.getSupervisorSocket(), "--artifacts-socket",
        options.getArtifactsSocket(),
        "--kms-socket", options.getKmsSocket()));
    return run(line.toArray(String[]::new));
  }

  public int cloudeko(ProjectFolder project, ServiceDeployment services, String... arguments) {
    return cloudeko(options(project, services), arguments);
  }

  public int cloudeko(ProjectFolder project, String... arguments) {
    return cloudeko(new OrchestratorOptions().setProjectFolder(project.getFolder().toString()).setDataFolder(project
        .getDataFolder().toString()).setRuntimeFolder(project.getRuntimeFolder().toString())
        .setSupervisorSocket(project.getFolder().resolve("supervisor.sock").toString())
        .setArtifactsSocket(project.getFolder().resolve("artifacts.sock").toString()).setKmsSocket(project.getFolder()
            .resolve("kms.sock").toString()),
        arguments);
  }

  public OrchestratorOptions options(ProjectFolder project, ServiceDeployment services) {
    return new OrchestratorOptions().setProjectFolder(project.getFolder().toString()).setDataFolder(project.getDataFolder()
        .toString()).setRuntimeFolder(project.getRuntimeFolder().toString()).setSupervisorSocket(services.getSupervisorSocket())
        .setArtifactsSocket(services
            .getArtifactsSocket())
        .setKmsSocket(services.getKmsSocket());
  }

  public void succeed(ProjectFolder project, ServiceDeployment services, String... arguments) {
    if (cloudeko(project, services, arguments) != 0) {
      throw new IllegalStateException(error());
    }
  }

  public PipedOutputStream pipeInput() {
    try {
      PipedOutputStream writer = new PipedOutputStream();
      System.setIn(new PipedInputStream(writer));
      return writer;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  public void input(String text) {
    System.setIn(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
  }

  public String output() {
    return standardOutput.toString(StandardCharsets.UTF_8);
  }

  public void awaitOutput(String text, Duration timeout) throws InterruptedException, TimeoutException {
    long deadline = System.nanoTime() + timeout.toNanos();
    synchronized (standardOutput) {
      while (!output().contains(text)) {
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0) {
          throw new TimeoutException("The output has no " + text + " after " + timeout + ":\n" + output() + error());
        }
        TimeUnit.NANOSECONDS.timedWait(standardOutput, remaining);
      }
    }
  }

  public String error() {
    return standardError.toString(StandardCharsets.UTF_8);
  }

  @Override
  public void close() {
    System.setOut(systemOutput);
    System.setErr(systemError);
    System.setIn(systemInput);
  }
}
