package dev.cloudeko.model.annotation;

/**
 * How a workload shows that it is ready: the YAML key {@code ready}. A workload has at most one.
 */
public sealed interface ReadyCheck extends Annotation permits HttpReadyCheck, TcpReadyCheck, SocketReadyCheck {
}
