package dev.cloudeko.runtime;

import dev.cloudeko.model.ArtifactLock;
import io.vertx.codegen.annotations.DataObject;

/**
 * The options of a provider for one environment: the application and environment it works for, the project folder,
 * the data folder and the environment's folder in it, the runtime folder, the service sockets, and the
 * {@link ArtifactLock} of the project.
 */
@DataObject
public class ProviderOptions {

  private String application;
  private String environment;
  private String projectFolder;
  private String dataFolder;
  private String environmentFolder;
  private String runtimeFolder;
  private String supervisorSocket;
  private String artifactsSocket;
  private String kmsSocket;
  private boolean isBundle;
  private ArtifactLock artifactLock;

  /**
   * @return the name of the application, which names what a provider keeps in the services
   */
  public String getApplication() {
    return application;
  }

  public ProviderOptions setApplication(String application) {
    this.application = application;
    return this;
  }

  public String getEnvironment() {
    return environment;
  }

  public ProviderOptions setEnvironment(String environment) {
    this.environment = environment;
    return this;
  }

  /**
   * @return the folder of {@code cloudeko.yaml}, which relative paths start from
   */
  public String getProjectFolder() {
    return projectFolder;
  }

  public ProviderOptions setProjectFolder(String projectFolder) {
    this.projectFolder = projectFolder;
    return this;
  }

  /**
   * @return the data folder, with what every environment shares: the build cache and the service data
   */
  public String getDataFolder() {
    return dataFolder;
  }

  public ProviderOptions setDataFolder(String dataFolder) {
    this.dataFolder = dataFolder;
    return this;
  }

  /**
   * @return the folder of the environment in the data folder, {@code <DATA>/environments/<NAME>}, with what belongs
   * to it alone: its state, its secrets, and the files of its workloads
   */
  public String getEnvironmentFolder() {
    return environmentFolder;
  }

  public ProviderOptions setEnvironmentFolder(String environmentFolder) {
    this.environmentFolder = environmentFolder;
    return this;
  }

  /**
   * @return the runtime folder, with the sockets and other runtime files: those of the services, and
   * {@code <RUNTIME>/<ENVIRONMENT>/} for those of the environment's workloads
   */
  public String getRuntimeFolder() {
    return runtimeFolder;
  }

  public ProviderOptions setRuntimeFolder(String runtimeFolder) {
    this.runtimeFolder = runtimeFolder;
    return this;
  }

  public String getSupervisorSocket() {
    return supervisorSocket;
  }

  public ProviderOptions setSupervisorSocket(String supervisorSocket) {
    this.supervisorSocket = supervisorSocket;
    return this;
  }

  public String getArtifactsSocket() {
    return artifactsSocket;
  }

  public ProviderOptions setArtifactsSocket(String artifactsSocket) {
    this.artifactsSocket = artifactsSocket;
    return this;
  }

  public String getKmsSocket() {
    return kmsSocket;
  }

  public ProviderOptions setKmsSocket(String kmsSocket) {
    this.kmsSocket = kmsSocket;
    return this;
  }

  /**
   * @return {@code true} when the project folder is an unpacked bundle, where no build runs and every download comes
   * from the bundle
   */
  public boolean isBundle() {
    return isBundle;
  }

  public ProviderOptions setBundle(boolean isBundle) {
    this.isBundle = isBundle;
    return this;
  }

  /**
   * @return the SHA-256 digest of each download URL in the project
   */
  public ArtifactLock getArtifactLock() {
    return artifactLock;
  }

  public ProviderOptions setArtifactLock(ArtifactLock artifactLock) {
    this.artifactLock = artifactLock;
    return this;
  }
}
