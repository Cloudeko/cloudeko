package dev.cloudeko.engine.tests.engine;

import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.provider.impl.SchemaFile;
import dev.cloudeko.engine.provider.internal.PlannedChange;
import dev.cloudeko.engine.provider.internal.Provider;
import dev.cloudeko.engine.provider.internal.TypeSchema;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.json.JsonObject;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class FakeProvider implements Provider {

  private final String section;
  private final List<String> calls;
  private final Map<String, JsonObject> resources = new LinkedHashMap<>();
  private final Map<String, JsonObject> keysByAddress = new HashMap<>();
  private final Map<String, JsonObject> priorsByAddress = new HashMap<>();
  private final Set<String> failing = new HashSet<>();
  private Future<Void> gate = Future.succeededFuture();
  private int started;
  private long pid = 1000;

  public FakeProvider(String section, List<String> calls) {
    this.section = section;
    this.calls = calls;
  }

  @Override
  public Future<TypeSchema> getSchema() {
    return Future.succeededFuture(new SchemaFile(section).read());
  }

  @Override
  public Future<PlannedChange> plan(String address, JsonObject prior, JsonObject keys, Set<String> changedKeys) {
    if (prior == null) {
      return Future.succeededFuture(new PlannedChange(ChangeAction.CREATE, knownBeforeApply(address)));
    }
    if (changedKeys.isEmpty()) {
      return Future.succeededFuture(new PlannedChange(null, prior));
    }
    ChangeAction action = section.equals("workloads") ? ChangeAction.REPLACE : ChangeAction.UPDATE;
    return Future.succeededFuture(new PlannedChange(action, knownBeforeApply(address)));
  }

  @Override
  public Future<JsonObject> apply(String address, JsonObject prior, JsonObject keys) {
    calls.add("apply " + address);
    started++;
    return gate.compose(_ -> {
      if (failing.contains(address)) {
        return Future.failedFuture(new IllegalStateException("the fake fails to apply " + address));
      }
      JsonObject attributes = knownBeforeApply(address);
      if (section.equals("workloads")) {
        attributes.put("pid", pid++);
      }
      resources.put(address, attributes.copy());
      keysByAddress.put(address, keys);
      priorsByAddress.put(address, prior);
      return Future.succeededFuture(attributes);
    });
  }

  @Override
  public Future<JsonObject> read(String address, JsonObject prior) {
    JsonObject attributes = resources.get(address);
    return Future.succeededFuture(attributes == null ? null : attributes.copy());
  }

  @Override
  public Future<Void> delete(String address, JsonObject prior) {
    calls.add("delete " + address);
    resources.remove(address);
    return Future.succeededFuture();
  }

  public JsonObject getKeys(String address) {
    return keysByAddress.get(address);
  }

  public JsonObject getPrior(String address) {
    return priorsByAddress.get(address);
  }

  public int getStarted() {
    return started;
  }

  public FakeProvider fail(String address) {
    failing.add(address);
    return this;
  }

  public FakeProvider hold(Promise<Void> gate) {
    this.gate = gate.future();
    return this;
  }

  public void forget(String address) {
    resources.remove(address);
  }

  private JsonObject knownBeforeApply(String address) {
    String name = address.substring(section.length() + 1);
    int port = 40000 + Math.floorMod(name.hashCode(), 1000);
    return switch (section) {
      case "artifacts" -> new JsonObject().put("dir", "/artifacts/" + name).put("digest", "sha256:" + name);
      case "builds" -> new JsonObject().put("output", "/builds/" + name + ".jar").put("digest", "sha256:" + name);
      case "files" -> new JsonObject().put("path", "/files/" + name).put("digest", "sha256:" + name);
      case "secrets" -> new JsonObject().put("value", "hunter2");
      case "workloads" -> new JsonObject().put("data", "/data/" + name).put("url", "http://127.0.0.1:" + port).put(
          "ports", new JsonObject().put("http", port));
      default -> throw new IllegalArgumentException(section);
    };
  }
}
