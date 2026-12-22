package dev.cloudeko.orchestrator.tests;

import dev.cloudeko.model.Resource;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.DeleteRequest;
import dev.cloudeko.runtime.PlanRequest;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.Provider;
import dev.cloudeko.runtime.ReadRequest;
import dev.cloudeko.runtime.ReadResponse;
import dev.cloudeko.runtime.ResourceType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class DigestRecordingProvider implements Provider<Resource, JsonObject, JsonObject> {

  private final FakeProvider resources;
  private final Map<String, Map<String, String>> planned = new ConcurrentHashMap<>();
  private final Map<String, Map<String, String>> applied = new ConcurrentHashMap<>();

  DigestRecordingProvider(FakeProvider resources) {
    this.resources = resources;
  }

  @Override
  public ResourceType<Resource, JsonObject, JsonObject> getType() {
    return resources.getType();
  }

  @Override
  public Future<PlanResponse<JsonObject>> plan(PlanRequest<JsonObject, JsonObject> request) {
    planned.put(request.getAddress().toString(), request.getKeyDigests());
    return resources.plan(request);
  }

  @Override
  public Future<ApplyResponse<JsonObject>> apply(ApplyRequest<JsonObject, JsonObject> request) {
    applied.put(request.getAddress().toString(), request.getKeyDigests());
    return resources.apply(request);
  }

  @Override
  public Future<ReadResponse<JsonObject>> read(ReadRequest<JsonObject> request) {
    return resources.read(request);
  }

  @Override
  public Future<Void> delete(DeleteRequest<JsonObject> request) {
    return resources.delete(request);
  }

  Map<String, String> getPlanned(String address) {
    return planned.get(address);
  }

  Map<String, String> getApplied(String address) {
    return applied.get(address);
  }
}
