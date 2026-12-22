package dev.cloudeko.example.weather;

import dev.cloudeko.state.client.DeleteOptions;
import dev.cloudeko.state.client.SetOptions;
import dev.cloudeko.state.client.StateEntry;
import dev.cloudeko.state.client.StateEntryStream;
import dev.cloudeko.state.client.StateStore;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class TestStateStore implements StateStore {

  private final Clock clock;
  private final Map<String, StateEntry> entryByKey = new ConcurrentHashMap<>();
  private volatile boolean isRunning = true;

  TestStateStore(Clock clock) {
    this.clock = clock;
  }

  void stop() {
    isRunning = false;
  }

  Map<String, StateEntry> getEntryByKey() {
    return entryByKey;
  }

  @Override
  public String getName() {
    return "forecasts";
  }

  @Override
  public Future<StateEntry> get(String key) {
    if (!isRunning) {
      return Future.failedFuture("The state service does not run.");
    }
    StateEntry entry = entryByKey.get(key);
    return Future.succeededFuture(entry == null || !entry.getExpireTime().isAfter(clock.instant()) ? null : entry);
  }

  @Override
  public Future<StateEntry> set(String key, Object value) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Future<StateEntry> set(String key, Object value, SetOptions options) {
    if (!isRunning) {
      return Future.failedFuture("The state service does not run.");
    }
    StateEntry entry = new StateEntry().setKey(key).setValue(((JsonObject) value).copy()).setEtag(UUID.randomUUID()
        .toString()).setExpireTime(clock.instant().plusMillis(options.getTtl()));
    entryByKey.put(key, entry);
    return Future.succeededFuture(entry);
  }

  @Override
  public Future<Boolean> delete(String key) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Future<Boolean> delete(String key, DeleteOptions options) {
    throw new UnsupportedOperationException();
  }

  @Override
  public StateEntryStream list(String prefix) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Future<Long> deleteAll(String prefix) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Future<Void> close() {
    throw new UnsupportedOperationException();
  }
}
