package dev.cloudeko.runtime.testing.fake;

import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.DeleteRequest;
import dev.cloudeko.runtime.KeyCipher;
import dev.cloudeko.runtime.LockRequest;
import dev.cloudeko.runtime.PlanRequest;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.Provider;
import dev.cloudeko.runtime.ReadRequest;
import dev.cloudeko.runtime.ReadResponse;
import dev.cloudeko.runtime.ResourceLocker;
import dev.cloudeko.runtime.ResourceType;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.json.JsonObject;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class FakeProvider implements Provider<Resource, JsonObject, JsonObject>, ResourceLocker<JsonObject>, KeyCipher {

  private static final int NONCE_BYTES = 12;

  private final FakeType type;
  private final String section;
  private final List<String> calls;
  private final Map<ResourceAddress, JsonObject> resources = new LinkedHashMap<>();
  private final Map<ResourceAddress, JsonObject> keysByAddress = new HashMap<>();
  private final Map<ResourceAddress, JsonObject> priorsByAddress = new HashMap<>();
  private final Map<ResourceAddress, JsonObject> deletedByAddress = new HashMap<>();
  private final Set<ResourceAddress> failing = new HashSet<>();
  private final Set<ResourceAddress> failingDeletions = new HashSet<>();
  private final Set<ResourceAddress> destroyed = new HashSet<>();
  private final SecureRandom random = new SecureRandom();
  private final SecretKeySpec cipherKey;
  private Future<Void> release = Future.succeededFuture();
  private int started;
  private long pid = 1000;

  public FakeProvider(ResourceType<?, ?, ?> type, List<String> calls) {
    this.type = new FakeType(type);
    this.section = type.getSection();
    this.calls = calls;
    byte[] key = new byte[32];
    random.nextBytes(key);
    this.cipherKey = new SecretKeySpec(key, "AES");
  }

  @Override
  public FakeType getType() {
    return type;
  }

  @Override
  public Future<PlanResponse<JsonObject>> plan(PlanRequest<JsonObject, JsonObject> request) {
    PlanResponse<JsonObject> response = new PlanResponse<>();
    if (request.getPrior() == null) {
      return Future.succeededFuture(response.setAction(ChangeAction.CREATE).setStatus(knownBeforeApply(request
          .getAddress())));
    }
    if (request.getChangedKeys().isEmpty()) {
      return Future.succeededFuture(response.setStatus(request.getPrior()));
    }
    return Future.succeededFuture(response.setAction(section.equals("workloads") ? ChangeAction.REPLACE
        : ChangeAction.UPDATE).setStatus(knownBeforeApply(request.getAddress())));
  }

  @Override
  public Future<ApplyResponse<JsonObject>> apply(ApplyRequest<JsonObject, JsonObject> request) {
    ResourceAddress address = request.getAddress();
    calls.add("apply " + address);
    started++;
    return release.compose(_ -> {
      if (failing.contains(address)) {
        return Future.failedFuture(new IllegalStateException("the fake fails to apply " + address));
      }
      JsonObject attributes = knownBeforeApply(address);
      if (section.equals("workloads")) {
        attributes.put("pid", pid++);
      }
      resources.put(address, attributes.copy());
      keysByAddress.put(address, request.getSpecification());
      priorsByAddress.put(address, request.getPrior());
      return Future.succeededFuture(new ApplyResponse<JsonObject>().setStatus(attributes));
    });
  }

  @Override
  public Future<ReadResponse<JsonObject>> read(ReadRequest<JsonObject> request) {
    JsonObject attributes = resources.get(request.getAddress());
    return Future.succeededFuture(new ReadResponse<JsonObject>().setStatus(attributes == null ? null
        : attributes
            .copy()));
  }

  @Override
  public Future<Void> delete(DeleteRequest<JsonObject> request) {
    calls.add("delete " + request.getAddress());
    if (failingDeletions.contains(request.getAddress())) {
      return Future.failedFuture(new IllegalStateException("the fake fails to delete " + request.getAddress()));
    }
    if (request.getPrior() != null) {
      deletedByAddress.put(request.getAddress(), request.getPrior());
    }
    if (request.isDestroyed()) {
      destroyed.add(request.getAddress());
    }
    resources.remove(request.getAddress());
    return Future.succeededFuture();
  }

  @Override
  public Future<ArtifactLock> lock(LockRequest<JsonObject> request) {
    String url = request.getSpecification().getString("url");
    if (request.getUnknownKeys().contains("url")) {
      return Future.failedFuture(new IllegalArgumentException(request.getAddress() + " reads other resources in url."));
    }
    if (url == null) {
      return Future.succeededFuture(new ArtifactLock());
    }
    calls.add("lock " + request.getAddress() + " " + url);
    return Future.succeededFuture(new ArtifactLock().put(url, "sha256:" + "%064x".formatted(url.hashCode()
        & 0xffffffffL)));
  }

  @Override
  public Future<Buffer> encrypt(Buffer key) {
    byte[] nonce = new byte[NONCE_BYTES];
    random.nextBytes(nonce);
    try {
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, cipherKey, new GCMParameterSpec(128, nonce));
      return Future.succeededFuture(Buffer.buffer(nonce).appendBytes(cipher.doFinal(key.getBytes())));
    } catch (GeneralSecurityException e) {
      return Future.failedFuture(e);
    }
  }

  @Override
  public Future<Buffer> decrypt(Buffer ciphertext) {
    byte[] sealed = ciphertext.getBytes();
    try {
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.DECRYPT_MODE, cipherKey, new GCMParameterSpec(128, sealed, 0, NONCE_BYTES));
      return Future.succeededFuture(Buffer.buffer(cipher.doFinal(Arrays.copyOfRange(sealed, NONCE_BYTES,
          sealed.length))));
    } catch (GeneralSecurityException | IllegalArgumentException e) {
      return Future.failedFuture(e);
    }
  }

  public JsonObject getKeys(String address) {
    return keysByAddress.get(new ResourceAddress(address));
  }

  public JsonObject getPrior(String address) {
    return priorsByAddress.get(new ResourceAddress(address));
  }

  public JsonObject getDeleted(String address) {
    return deletedByAddress.get(new ResourceAddress(address));
  }

  public boolean isDestroyed(String address) {
    return destroyed.contains(new ResourceAddress(address));
  }

  public int getStarted() {
    return started;
  }

  public FakeProvider fail(String address) {
    failing.add(new ResourceAddress(address));
    return this;
  }

  public FakeProvider failDeletion(String address) {
    failingDeletions.add(new ResourceAddress(address));
    return this;
  }

  public FakeProvider hold(Promise<Void> release) {
    this.release = release.future();
    return this;
  }

  public void forget(String address) {
    resources.remove(new ResourceAddress(address));
  }

  public FakeProvider change(String address, String attribute, Object value) {
    resources.get(new ResourceAddress(address)).put(attribute, value);
    return this;
  }

  private JsonObject knownBeforeApply(ResourceAddress address) {
    String name = address.getName();
    return switch (section) {
      case "artifacts" -> new JsonObject().put("dir", "/artifacts/" + name).put("digest", "sha256:" + name);
      case "builds" -> new JsonObject().put("dir", "/builds/" + name).put("key", "sha256:key-" + name).put("digest",
          "sha256:" + name);
      case "secrets" -> new JsonObject().put("value", "hunter2");
      case "workloads" -> new JsonObject().put("data", "/data/" + name).put("runtime", "/run/" + name);
      default -> throw new IllegalArgumentException(section);
    };
  }
}
