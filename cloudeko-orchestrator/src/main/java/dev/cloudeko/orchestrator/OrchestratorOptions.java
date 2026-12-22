package dev.cloudeko.orchestrator;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;

/**
 * The options of an orchestrator: its folders and the sockets of the services, which are all required, and whether
 * the project folder is an unpacked bundle. The data folder keeps what stays, and the runtime folder holds the sockets
 * and other runtime files, at a path short enough for a Unix domain socket.
 */
@DataObject
@JsonGen(publicConverter = false)
public class OrchestratorOptions {

  private String projectFolder;
  private String dataFolder;
  private String runtimeFolder;
  private String supervisorSocket;
  private String artifactsSocket;
  private String kmsSocket;
  private boolean isBundle;

  public OrchestratorOptions() {
  }

  public OrchestratorOptions(JsonObject json) {
    OrchestratorOptionsConverter.fromJson(json, this);
  }

  /**
   * @return the folder that contains {@code cloudeko.yaml}, or the folder of an unpacked bundle
   */
  public String getProjectFolder() {
    return projectFolder;
  }

  /**
   * Set the folder that contains {@code cloudeko.yaml}, or the folder of an unpacked bundle.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public OrchestratorOptions setProjectFolder(String projectFolder) {
    this.projectFolder = projectFolder;
    return this;
  }

  /**
   * @return the data folder: the folder of each environment, {@code environments/<NAME>/}, with its state, its
   * secrets, and the files of its workloads, and what the environments share, such as the build cache
   */
  public String getDataFolder() {
    return dataFolder;
  }

  /**
   * Set the data folder: the folder of each environment, {@code environments/<NAME>/}, with its state, its secrets,
   * and the files of its workloads, and what the environments share, such as the build cache.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public OrchestratorOptions setDataFolder(String dataFolder) {
    this.dataFolder = dataFolder;
    return this;
  }

  /**
   * @return the runtime folder, with the sockets and other runtime files: those of the services, and
   * {@code <ENVIRONMENT>/<WORKLOAD>/}, the {@code runtime} folder of each workload
   */
  public String getRuntimeFolder() {
    return runtimeFolder;
  }

  /**
   * Set the runtime folder, with the sockets and other runtime files: those of the services, and
   * {@code <ENVIRONMENT>/<WORKLOAD>/}, the {@code runtime} folder of each workload.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public OrchestratorOptions setRuntimeFolder(String runtimeFolder) {
    this.runtimeFolder = runtimeFolder;
    return this;
  }

  /**
   * @return the Unix domain socket of {@code cloudeko-supervisor}
   */
  public String getSupervisorSocket() {
    return supervisorSocket;
  }

  /**
   * Set the Unix domain socket of {@code cloudeko-supervisor}.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public OrchestratorOptions setSupervisorSocket(String supervisorSocket) {
    this.supervisorSocket = supervisorSocket;
    return this;
  }

  /**
   * @return the Unix domain socket of {@code cloudeko-artifacts}
   */
  public String getArtifactsSocket() {
    return artifactsSocket;
  }

  /**
   * Set the Unix domain socket of {@code cloudeko-artifacts}.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public OrchestratorOptions setArtifactsSocket(String artifactsSocket) {
    this.artifactsSocket = artifactsSocket;
    return this;
  }

  /**
   * @return the Unix domain socket of {@code cloudeko-kms}
   */
  public String getKmsSocket() {
    return kmsSocket;
  }

  /**
   * Set the Unix domain socket of {@code cloudeko-kms}.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public OrchestratorOptions setKmsSocket(String kmsSocket) {
    this.kmsSocket = kmsSocket;
    return this;
  }

  /**
   * @return whether the project folder is an unpacked bundle, which the immutable environments run from
   */
  public boolean isBundle() {
    return isBundle;
  }

  /**
   * Set whether the project folder is an unpacked bundle, which the immutable environments run from.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public OrchestratorOptions setBundle(boolean isBundle) {
    this.isBundle = isBundle;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    OrchestratorOptionsConverter.toJson(this, json);
    return json;
  }
}
