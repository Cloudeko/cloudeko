package dev.cloudeko.cli.tests;

import java.util.concurrent.TimeUnit;
import org.aesh.command.Executor;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.invocation.CommandInvocationConfiguration;
import org.aesh.command.shell.Shell;
import org.aesh.readline.prompt.Prompt;
import org.aesh.terminal.KeyAction;

public final class TestInvocation implements CommandInvocation {

  @Override
  public void print(String text, boolean isPaged) {
    System.out.print(text);
  }

  @Override
  public void println(String text, boolean isPaged) {
    System.out.println(text);
  }

  @Override
  public Shell getShell() {
    throw new UnsupportedOperationException();
  }

  @Override
  public void setPrompt(Prompt prompt) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Prompt getPrompt() {
    throw new UnsupportedOperationException();
  }

  @Override
  public String getHelpInfo(String command) {
    throw new UnsupportedOperationException();
  }

  @Override
  public String getHelpInfo() {
    throw new UnsupportedOperationException();
  }

  @Override
  public void stop() {
    throw new UnsupportedOperationException();
  }

  @Override
  public CommandInvocationConfiguration getConfiguration() {
    throw new UnsupportedOperationException();
  }

  @Override
  public KeyAction input() {
    throw new UnsupportedOperationException();
  }

  @Override
  public KeyAction input(long timeout, TimeUnit unit) {
    throw new UnsupportedOperationException();
  }

  @Override
  public String inputLine() {
    throw new UnsupportedOperationException();
  }

  @Override
  public String inputLine(Prompt prompt) {
    throw new UnsupportedOperationException();
  }

  @Override
  public void executeCommand(String input) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Executor<? extends CommandInvocation> buildExecutor(String line) {
    throw new UnsupportedOperationException();
  }
}
