/**
 * File sets, content digests, JSON files, downloads, and the limit of a socket path:
 * {@link dev.cloudeko.common.FileSet}, {@link dev.cloudeko.common.ContentDigest}, {@link dev.cloudeko.common.JsonFile},
 * {@link dev.cloudeko.common.Download}, and {@link dev.cloudeko.common.SocketPathLimit}. It also has a directed graph and its walker in
 * {@link dev.cloudeko.common.graph}.
 */
module dev.cloudeko.common {

  requires transitive io.vertx.core;

  exports dev.cloudeko.common;
  exports dev.cloudeko.common.graph;
}
