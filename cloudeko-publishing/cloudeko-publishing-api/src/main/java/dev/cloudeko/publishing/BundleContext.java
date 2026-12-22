package dev.cloudeko.publishing;

import dev.cloudeko.model.Project;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.Target;
import dev.cloudeko.publishing.impl.BundleContextImpl;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import java.util.List;
import java.util.Map;

/**
 * The context that the plugins of one pipeline run share: the project, the live environment whose builds and
 * artifacts go into the bundle, and the bundle entries so far, in memory.
 */
public interface BundleContext {

  /**
   * Creates the context of one pipeline run.
   *
   * @param environment the live environment whose builds and artifacts the bundle contains
   * @param target the target of the bundle, without {@code env}
   * @param distributionFolder the folder of the launchers and binaries that the bundle runs with
   * @param folder the folder that the bundle is written to
   */
  static BundleContext create(Vertx vertx, Project project, Environment environment, Target target,
      String distributionFolder, String folder) {
    return new BundleContextImpl(vertx, project, environment, target, distributionFolder, folder);
  }

  Vertx getVertx();

  Project getProject();

  /**
   * @return the live environment whose builds and artifacts the bundle contains
   */
  Environment getEnvironment();

  /**
   * @return the target of the bundle, without {@code env}
   */
  Target getTarget();

  /**
   * @return the folder of the launchers and binaries that the bundle runs with
   */
  String getDistributionFolder();

  /**
   * @return the absolute folder that the bundle is written to, named after the application, its version, and the
   * target
   */
  String getFolder();

  /**
   * @return the entries so far, in the order they were added
   */
  List<BundleEntry> getEntries();

  /**
   * Adds an entry. A plugin never overwrites the file of another plugin.
   *
   * @return a reference to this, so the API can be used fluently
   * @throws IllegalArgumentException when an entry with the same path exists
   */
  BundleContext add(BundleEntry entry);

  /**
   * Replaces an entry with another.
   *
   * @return a reference to this, so the API can be used fluently
   * @throws IllegalArgumentException when the bundle has no such entry, or when another entry has the path of
   * {@code with}
   */
  BundleContext replace(BundleEntry entry, BundleEntry with);

  /**
   * Plans the artifacts and builds of the environment, and the resources they read. The bundle contains the files of
   * those artifacts and builds once the plan is applied.
   */
  Future<Plan> plan();

  /**
   * Finds the files of each artifact or build of the environment, from its state.
   *
   * @param section {@code artifacts} or {@code builds}
   * @return a future that completes with each path in the bundle and the absolute path of the file or folder that
   * goes there, or fails when the section is neither {@code artifacts} nor {@code builds}, or when the state does not
   * have a resource of the section
   */
  Future<Map<String, String>> pack(String section);
}
