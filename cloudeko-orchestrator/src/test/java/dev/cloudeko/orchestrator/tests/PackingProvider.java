package dev.cloudeko.orchestrator.tests;

import dev.cloudeko.model.Resource;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.DeleteRequest;
import dev.cloudeko.runtime.PackRequest;
import dev.cloudeko.runtime.PlanRequest;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.Provider;
import dev.cloudeko.runtime.ReadRequest;
import dev.cloudeko.runtime.ReadResponse;
import dev.cloudeko.runtime.ResourcePacker;
import dev.cloudeko.runtime.ResourceType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.Map;

final class PackingProvider implements Provider<Resource, JsonObject, JsonObject>,
    ResourcePacker<JsonObject, JsonObject> {

  private final FakeProvider resources;

  PackingProvider(FakeProvider resources) {
    this.resources = resources;
  }

  @Override
  public ResourceType<Resource, JsonObject, JsonObject> getType() {
    return resources.getType();
  }

  @Override
  public Future<PlanResponse<JsonObject>> plan(PlanRequest<JsonObject, JsonObject> request) {
    return resources.plan(request);
  }

  @Override
  public Future<ApplyResponse<JsonObject>> apply(ApplyRequest<JsonObject, JsonObject> request) {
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

  @Override
  public Future<Map<String, String>> pack(PackRequest<JsonObject, JsonObject> request) {
    return Future.succeededFuture(Map.of(request.getAddress().getSection() + "/" + request.getAddress().getName(),
        request.getStatus().getString("dir")));
  }
}
