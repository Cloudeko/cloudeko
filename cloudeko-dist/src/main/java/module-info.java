/**
 * The {@code cloudeko} binary.
 */
module dev.cloudeko.dist {

  requires dev.cloudeko.cli;
  requires dev.cloudeko.publishing.plugins;
  requires dev.cloudeko.runtime.artifacts;
  requires dev.cloudeko.runtime.kms;
  requires dev.cloudeko.runtime.local;
  requires dev.cloudeko.runtime.supervisor;
}
