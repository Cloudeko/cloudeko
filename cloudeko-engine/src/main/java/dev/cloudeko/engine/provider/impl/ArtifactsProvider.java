package dev.cloudeko.engine.provider.impl;

import dev.cloudeko.artifacts.api.v1.Artifact;
import dev.cloudeko.artifacts.api.v1.ArtifactServiceGrpcClient;
import dev.cloudeko.artifacts.api.v1.DeleteReferenceRequest;
import dev.cloudeko.artifacts.api.v1.Download;
import dev.cloudeko.artifacts.api.v1.DownloadState;
import dev.cloudeko.artifacts.api.v1.GetArtifactRequest;
import dev.cloudeko.artifacts.api.v1.HttpSource;
import dev.cloudeko.artifacts.api.v1.ListReferencesRequest;
import dev.cloudeko.artifacts.api.v1.PathSource;
import dev.cloudeko.artifacts.api.v1.PruneRequest;
import dev.cloudeko.artifacts.api.v1.StartDownloadRequest;
import dev.cloudeko.artifacts.api.v1.WatchDownloadsRequest;
import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.provider.internal.PlannedChange;
import dev.cloudeko.engine.provider.internal.Provider;
import dev.cloudeko.engine.provider.internal.TypeSchema;
import io.vertx.core.Future;
import io.vertx.core.file.FileSystem;
import io.vertx.core.json.JsonObject;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Brings the files of each artifact into {@code cloudeko-artifacts}, under the reference {@code <APPLICATION>/<NAME>}.
 * A path is downloaded at each plan, so a change of its files changes its digest. A url is downloaded only when it is
 * created, its keys change or it is replaced, and the digest of the file it received is kept in the state.
 */
public final class ArtifactsProvider implements Provider {

  private final ArtifactServiceGrpcClient artifacts;
  private final FileSystem fileSystem;
  private final String projectFolder;
  private final String application;

  public ArtifactsProvider(ArtifactServiceGrpcClient artifacts, FileSystem fileSystem, String projectFolder,
      String application) {
    this.artifacts = artifacts;
    this.fileSystem = fileSystem;
    this.projectFolder = projectFolder;
    this.application = application;
  }

  @Override
  public Future<TypeSchema> getSchema() {
    return Future.succeededFuture(new SchemaFile("artifacts").read());
  }

  @Override
  public Future<PlannedChange> plan(String address, JsonObject prior, JsonObject keys, Set<String> changedKeys) {
    if (!keys.containsKey("path") && !keys.containsKey("url")) {
      return Future.succeededFuture(new PlannedChange(prior == null ? ChangeAction.CREATE : ChangeAction.UPDATE,
          new JsonObject()));
    }
    if (keys.containsKey("url")) {
      return Future.succeededFuture(prior != null && changedKeys.isEmpty() ? new PlannedChange(null, prior)
          : new PlannedChange(prior == null ? ChangeAction.CREATE : ChangeAction.UPDATE, new JsonObject()));
    }
    return download(address, keys, List.of()).map(attributes -> {
      if (prior == null) {
        return new PlannedChange(ChangeAction.CREATE, attributes);
      }
      return attributes.equals(prior) && changedKeys.isEmpty() ? new PlannedChange(null, prior)
          : new PlannedChange(ChangeAction.UPDATE, attributes);
    });
  }

  @Override
  public Future<JsonObject> apply(String address, JsonObject prior, JsonObject keys) {
    return download(address, keys, List.of(application + "/" + address.substring("artifacts.".length())));
  }

  @Override
  public Future<JsonObject> read(String address, JsonObject prior) {
    String reference = application + "/" + address.substring("artifacts.".length());
    return artifacts.listReferences(ListReferencesRequest.newBuilder().setPrefix(reference).build()).map(
        listed -> listed.getReferencesList().stream().anyMatch(found -> found.getName().equals(reference) && found
            .getDigest().equals(prior.getString("digest"))) ? prior : null);
  }

  @Override
  public Future<Void> delete(String address, JsonObject prior) {
    return artifacts.deleteReference(DeleteReferenceRequest.newBuilder().setName(application + "/" + address.substring(
        "artifacts.".length())).build())
        .compose(_ -> artifacts.prune(PruneRequest.getDefaultInstance())).mapEmpty();
  }

  /**
   * Downloads the path or the url of an artifact, and returns its {@code dir} and {@code digest}.
   */
  private Future<JsonObject> download(String address, JsonObject keys, List<String> references) {
    StartDownloadRequest.Builder request = StartDownloadRequest.newBuilder().addAllReferences(references);
    if (keys.containsKey("url")) {
      request.setHttp(HttpSource.newBuilder().addUrls(keys.getString("url")));
    } else {
      request.setPath(PathSource.newBuilder().setPath(Path.of(projectFolder).resolve(keys.getString("path"))
          .normalize().toString()));
    }
    int strip = keys.getInteger("strip", 0);
    return artifacts.startDownload(request.build()).compose(
        started -> artifacts.watchDownloads(WatchDownloadsRequest
            .newBuilder().addIds(started.getId()).build()))
        .compose(changes -> changes.collect(Collectors.toList()))
        .compose(downloads -> finish(address, downloads.getLast())).compose(artifact -> strip(address, artifact
            .getFolder(), strip, strip).map(
                folder -> new JsonObject().put("dir", folder).put("digest", artifact
                    .getDigest())));
  }

  private Future<Artifact> finish(String address, Download download) {
    if (download.getState() != DownloadState.DOWNLOAD_STATE_SUCCEEDED) {
      return Future.failedFuture(new IllegalStateException(address + " cannot be downloaded: " + download
          .getError()));
    }
    return artifacts.getArtifact(GetArtifactRequest.newBuilder().setDigest(download.getDigest()).build());
  }

  /**
   * Drops the leading folders of an artifact's files.
   *
   * @param levels how many folders are left to drop
   */
  private Future<String> strip(String address, String folder, int levels, int strip) {
    if (levels == 0) {
      return Future.succeededFuture(folder);
    }
    return fileSystem.readDir(folder).compose(entries -> entries.size() == 1 ? fileSystem.props(entries.getFirst())
        .map(properties -> properties.isDirectory() ? entries.getFirst() : null) : Future.succeededFuture())
        .compose(top -> top == null ? Future.failedFuture(new IllegalStateException(address + " has strip: " + strip
            + ", and the files of its artifact do not all share " + strip + " leading folders."))
            : strip(address, top, levels - 1, strip));
  }
}
