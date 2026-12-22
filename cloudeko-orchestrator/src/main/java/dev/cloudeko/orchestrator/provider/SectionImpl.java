package dev.cloudeko.orchestrator.provider;

import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.DeleteRequest;
import dev.cloudeko.runtime.KeyReader;
import dev.cloudeko.runtime.LockRequest;
import dev.cloudeko.runtime.PackRequest;
import dev.cloudeko.runtime.PlanRequest;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.Provider;
import dev.cloudeko.runtime.ReadRequest;
import dev.cloudeko.runtime.ReadResponse;
import dev.cloudeko.runtime.ResourceLocker;
import dev.cloudeko.runtime.ResourcePacker;
import dev.cloudeko.runtime.ResourceType;
import dev.cloudeko.runtime.SourceWatcher;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.Map;
import java.util.Set;

@SuppressWarnings("unchecked")
final class SectionImpl<R extends Resource, K, A> implements Section {

  private final Provider<R, K, A> provider;
  private final ResourceType<R, K, A> type;

  SectionImpl(Provider<R, K, A> provider) {
    this.provider = provider;
    this.type = provider.getType();
  }

  @Override
  public Provider<R, K, A> getProvider() {
    return provider;
  }

  @Override
  public Set<String> getSensitive() {
    return type.getSensitive();
  }

  @Override
  public Object specify(Resource resource, KeyReader reader) {
    return specify(type, resource, reader);
  }

  @Override
  public Future<PlanResponse<JsonObject>> plan(PlanRequest<Object, JsonObject> request) {
    PlanRequest<K, A> typed = new PlanRequest<K, A>()
        .setAddress(request.getAddress())
        .setPrior(status(request.getPrior()))
        .setSpecification((K) request.getSpecification())
        .setChangedKeys(request.getChangedKeys())
        .setKeyDigests(request.getKeyDigests());
    return provider.plan(typed)
        .map(response -> new PlanResponse<JsonObject>()
            .setAction(response.getAction())
            .setStatus(json(response.getStatus())));
  }

  @Override
  public Future<ApplyResponse<JsonObject>> apply(ApplyRequest<Object, JsonObject> request) {
    ApplyRequest<K, A> typed = new ApplyRequest<K, A>()
        .setAddress(request.getAddress())
        .setPrior(status(request.getPrior()))
        .setSpecification((K) request.getSpecification())
        .setKeyDigests(request.getKeyDigests());
    return provider.apply(typed).map(response -> new ApplyResponse<JsonObject>().setStatus(json(response.getStatus())));
  }

  @Override
  public Future<ReadResponse<JsonObject>> read(ReadRequest<JsonObject> request) {
    ReadRequest<A> typed = new ReadRequest<A>().setAddress(request.getAddress()).setPrior(status(request.getPrior()));
    return provider.read(typed).map(response -> new ReadResponse<JsonObject>().setStatus(json(response.getStatus())));
  }

  @Override
  public Future<Void> delete(DeleteRequest<JsonObject> request) {
    return provider.delete(new DeleteRequest<A>().setAddress(request.getAddress()).setDestroyed(request.isDestroyed())
        .setPrior(status(request
            .getPrior())));
  }

  @Override
  public Future<String> fingerprint(Object specification) {
    if (provider instanceof SourceWatcher<?> watcher) {
      return ((SourceWatcher<K>) watcher).fingerprint((K) specification);
    }
    return Future.succeededFuture();
  }

  @Override
  public Future<ArtifactLock> lock(LockRequest<Object> request) {
    if (!(provider instanceof ResourceLocker<?> locker)) {
      return Future.succeededFuture(new ArtifactLock());
    }
    LockRequest<K> typed = new LockRequest<K>()
        .setAddress(request.getAddress())
        .setSpecification((K) request.getSpecification())
        .setUnknownKeys(request.getUnknownKeys());
    return ((ResourceLocker<K>) locker).lock(typed);
  }

  @Override
  public Future<Map<String, String>> pack(PackRequest<Object, JsonObject> request) {
    if (!(provider instanceof ResourcePacker<?, ?> packer)) {
      return Future.succeededFuture(Map.of());
    }
    PackRequest<K, A> typed = new PackRequest<K, A>()
        .setAddress(request.getAddress())
        .setSpecification((K) request.getSpecification())
        .setStatus(status(request.getStatus()));
    return ((ResourcePacker<K, A>) packer).pack(typed);
  }

  private <R extends Resource> K specify(ResourceType<R, K, A> type, Resource resource, KeyReader reader) {
    if (!type.getResourceClass().isInstance(resource)) {
      throw new ProjectException(resource.getLocation(), resource.getAddress() + " is not a resource of "
          + "the section " + type.getSection() + ".");
    }
    return type.specify(type.getResourceClass().cast(resource), reader);
  }

  private A status(JsonObject json) {
    return json == null ? null : type.attributesFromJson(json);
  }

  private JsonObject json(A status) {
    return status == null ? null : type.toJson(status);
  }
}
