/**
 * A reader that turns {@code cloudeko.yaml}, the values file for each environment, and {@code cloudeko.lock} into a
 * {@link dev.cloudeko.model.Project}.
 */
module dev.cloudeko.yaml {

  requires transitive dev.cloudeko.model;
  requires transitive io.vertx.core;
  requires org.snakeyaml.engine;

  exports dev.cloudeko.yaml;
  exports dev.cloudeko.yaml.impl to dev.cloudeko.yaml.tests;
}
