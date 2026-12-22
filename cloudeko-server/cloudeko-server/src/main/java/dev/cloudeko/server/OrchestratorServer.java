package dev.cloudeko.server;

import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.server.impl.OrchestratorServerImpl;
import io.vertx.core.Deployable;

/**
 * The service {@code cloudeko.v1.OrchestratorService} for every environment of an application, over gRPC and
 * HTTP/JSON on a Unix domain socket. Each call names its environment. Deploying it deletes a file at the socket's
 * path, such as the socket of a run that crashed, and opens the socket. Undeploying it closes the socket.
 */
public interface OrchestratorServer extends Deployable {

  /**
   * Creates the service. Deploying it fails with an {@link IllegalArgumentException} when the socket path is longer
   * than {@link dev.cloudeko.common.SocketPathLimit#BYTES}, and with a {@link java.net.SocketException} naming the
   * socket when the socket cannot be opened.
   *
   * @param application the application to serve, from a deployed orchestrator
   * @param socket the path of the Unix domain socket, such as {@code <DATA>/cloudeko.sock}
   * @return the service, not deployed yet
   */
  static OrchestratorServer create(Application application, String socket) {
    return new OrchestratorServerImpl(application, socket);
  }
}
