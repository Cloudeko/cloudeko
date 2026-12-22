package dev.cloudeko.runtime.supervisor;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;

/**
 * The key {@code ready} of a workload. It has exactly one check: an HTTP URL that returns a 2xx status, a
 * {@code <HOST>:<PORT>} that accepts a TCP connection, or a Unix domain socket path that accepts one. Its
 * {@code timeout}, such as {@code 60s}, is how long an apply waits for the check to pass. It is {@code null} for the
 * default of {@code 60s}.
 */
@DataObject
@JsonGen(publicConverter = false)
public class WorkloadReady {

  private String http;
  private String tcp;
  private String socket;
  private String timeout;

  public WorkloadReady() {
  }

  public WorkloadReady(JsonObject json) {
    WorkloadReadyConverter.fromJson(json, this);
  }

  public String getHttp() {
    return http;
  }

  public WorkloadReady setHttp(String http) {
    this.http = http;
    return this;
  }

  public String getTcp() {
    return tcp;
  }

  public WorkloadReady setTcp(String tcp) {
    this.tcp = tcp;
    return this;
  }

  public String getSocket() {
    return socket;
  }

  public WorkloadReady setSocket(String socket) {
    this.socket = socket;
    return this;
  }

  public String getTimeout() {
    return timeout;
  }

  public WorkloadReady setTimeout(String timeout) {
    this.timeout = timeout;
    return this;
  }
}
