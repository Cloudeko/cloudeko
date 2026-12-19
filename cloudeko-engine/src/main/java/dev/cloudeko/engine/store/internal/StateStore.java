package dev.cloudeko.engine.store.internal;

import io.vertx.core.Future;
import io.vertx.core.file.AsyncFile;

/**
 * The state of an environment: {@code state.json} and {@code state.lock} in the data folder.
 */
public interface StateStore {

  /**
   * @return the state, or a state of serial 0 without resources when there is no file. It fails when the file belongs
   * to another application or target.
   */
  Future<State> read();

  /**
   * @return {@code state.lock}, open and locked: closing it releases the lock. It fails when another apply holds it.
   */
  Future<AsyncFile> lock();

  /**
   * Writes the state whole, with this application, its version and the target, into a temporary file, and renames
   * it over {@code state.json}.
   */
  Future<Void> write(State state);
}
