package dev.cloudeko.engine;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;

/**
 * The folders and the services' sockets of an engine. All are required.
 */
@DataObject
@JsonGen(publicConverter = false)
public class EngineOptions {

  private String projectFolder;
  private String dataFolder;
  private String supervisorSocket;
  private String artifactsSocket;
  private String kmsSocket;
  private boolean offline;

  public EngineOptions() {
  }

  public EngineOptions(JsonObject json) {
    EngineOptionsConverter.fromJson(json, this);
  }

  /**
   * @return the folder of cloudeko.yaml, or of an unpacked bundle
   */
  public String getProjectFolder() {
    return projectFolder;
  }

  /**
   * Set the folder of cloudeko.yaml, or of an unpacked bundle.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public EngineOptions setProjectFolder(String projectFolder) {
    this.projectFolder = projectFolder;
    return this;
  }

  /**
   * @return where the engine keeps its state, secrets and the services' data
   */
  public String getDataFolder() {
    return dataFolder;
  }

  /**
   * Set where the engine keeps its state, secrets and the services' data.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public EngineOptions setDataFolder(String dataFolder) {
    this.dataFolder = dataFolder;
    return this;
  }

  /**
   * @return the socket of cloudeko-supervisor
   */
  public String getSupervisorSocket() {
    return supervisorSocket;
  }

  /**
   * Set the socket of cloudeko-supervisor.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public EngineOptions setSupervisorSocket(String supervisorSocket) {
    this.supervisorSocket = supervisorSocket;
    return this;
  }

  /**
   * @return the socket of cloudeko-artifacts
   */
  public String getArtifactsSocket() {
    return artifactsSocket;
  }

  /**
   * Set the socket of cloudeko-artifacts.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public EngineOptions setArtifactsSocket(String artifactsSocket) {
    this.artifactsSocket = artifactsSocket;
    return this;
  }

  /**
   * @return the socket of cloudeko-kms
   */
  public String getKmsSocket() {
    return kmsSocket;
  }

  /**
   * Set the socket of cloudeko-kms.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public EngineOptions setKmsSocket(String kmsSocket) {
    this.kmsSocket = kmsSocket;
    return this;
  }

  /**
   * @return whether artifacts come only from the bundle, as on a server
   */
  public boolean isOffline() {
    return offline;
  }

  /**
   * Set whether artifacts come only from the bundle, as on a server.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public EngineOptions setOffline(boolean offline) {
    this.offline = offline;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    EngineOptionsConverter.toJson(this, json);
    return json;
  }
}
