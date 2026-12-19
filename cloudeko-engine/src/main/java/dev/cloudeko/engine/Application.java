package dev.cloudeko.engine;

import io.vertx.codegen.annotations.VertxGen;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.List;

/**
 * The application of {@code cloudeko.yaml}, as the engine read and checked it.
 */
@VertxGen
public interface Application {

  String getName();

  String getVersion();

  List<Target> getTargets();

  /**
   * Checks every environment for every target: the selectors, the references, the keys and the values files. Fails with
   * the first error, which names the file, the line and what is wrong.
   */
  Future<Void> validate();

  /**
   * @return the JSON Schema of {@code cloudeko.yaml}, from the engine's sections and the providers' schemas
   */
  JsonObject getSchema();

  /**
   * Resolves every artifact for every target and writes {@code cloudeko.lock}.
   */
  Future<LockResult> lock();

  /**
   * Runs the builds, packs every artifact of a target, and writes the bundle into a folder.
   *
   * @return the path of the bundle's archive
   */
  Future<String> bundle(Target target, String folder);

  /**
   * @throws IllegalArgumentException when {@code environments} has no environment of that name
   */
  Environment environment(String name);
}
