package dev.cloudeko.orchestrator.state;

import io.vertx.core.Future;
import io.vertx.core.file.AsyncFile;

public interface StateStore {

  Future<State> read();

  Future<AsyncFile> lock();

  Future<Void> write(State state);

  Future<Void> delete();
}
