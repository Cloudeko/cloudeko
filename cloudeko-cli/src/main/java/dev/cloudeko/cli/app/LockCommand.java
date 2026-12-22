package dev.cloudeko.cli.app;

import dev.cloudeko.cli.Cloudeko;
import dev.cloudeko.common.JsonFile;
import io.vertx.core.json.JsonObject;
import java.util.Map;
import java.util.TreeMap;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "lock", description = "Downloads each artifact URL of every target and environment once, and writes its sha256 digest into cloudeko.lock.", generateHelp = true)
public final class LockCommand implements Command<CommandInvocation> {

  @ParentCommand
  Cloudeko cloudeko;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    return cloudeko.connect(connection -> {
      Map<String, String> digests = new TreeMap<>(connection.await(connection.getApplication().lock()).getDigests());
      String file = connection.getOptions().getProjectFolder() + "/cloudeko.lock";
      connection.await(JsonFile.create(connection.getVertx(), file).write(new JsonObject(new TreeMap<>(digests))));
      digests.forEach((url, digest) -> invocation.println(url + ": " + digest));
      invocation.println("Locked " + digests.size() + " URLs in cloudeko.lock.");
      return CommandResult.SUCCESS;
    });
  }
}
