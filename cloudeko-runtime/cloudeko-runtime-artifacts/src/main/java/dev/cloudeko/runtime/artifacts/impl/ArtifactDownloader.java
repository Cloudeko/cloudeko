package dev.cloudeko.runtime.artifacts.impl;

import dev.cloudeko.artifacts.api.v1.Artifact;
import dev.cloudeko.artifacts.api.v1.ArtifactServiceGrpcClient;
import dev.cloudeko.artifacts.api.v1.Download;
import dev.cloudeko.artifacts.api.v1.DownloadState;
import dev.cloudeko.artifacts.api.v1.GetArtifactRequest;
import dev.cloudeko.artifacts.api.v1.StartDownloadRequest;
import dev.cloudeko.artifacts.api.v1.WatchDownloadsRequest;
import dev.cloudeko.model.ResourceAddress;
import io.vertx.core.Future;
import io.vertx.core.file.FileProps;
import io.vertx.core.file.FileSystem;
import java.util.List;
import java.util.stream.Collectors;

final class ArtifactDownloader {

  private final ArtifactServiceGrpcClient artifacts;
  private final FileSystem fileSystem;

  ArtifactDownloader(ArtifactServiceGrpcClient artifacts, FileSystem fileSystem) {
    this.artifacts = artifacts;
    this.fileSystem = fileSystem;
  }

  Future<Artifact> download(ResourceAddress address, StartDownloadRequest request) {
    return artifacts.startDownload(request).compose(started -> artifacts.watchDownloads(WatchDownloadsRequest
        .newBuilder().addIds(started.getId()).build())).compose(changes -> changes.collect(Collectors.toList()))
        .compose(downloads -> finish(address, downloads.getLast()));
  }

  Future<Artifact> get(String digest) {
    return artifacts.getArtifact(GetArtifactRequest.newBuilder().setDigest(digest).build());
  }

  Future<String> strip(ResourceAddress address, String folder, int levels, int strip) {
    if (levels == 0) {
      return Future.succeededFuture(folder);
    }
    Future<List<String>> entries = fileSystem.readDir(folder);
    return entries.compose(found -> found.size() == 1 ? fileSystem.props(found.getFirst())
        : Future.<FileProps> succeededFuture()).compose(properties -> properties != null && properties.isDirectory()
            ? strip(address, entries.result().getFirst(), levels - 1, strip)
            : Future.failedFuture(new IllegalStateException(address + " has strip: " + strip + ", and the files of "
                + "its artifact do not all share " + strip + " leading folders.")));
  }

  private Future<Artifact> finish(ResourceAddress address, Download download) {
    if (download.getState() != DownloadState.DOWNLOAD_STATE_SUCCEEDED) {
      return Future.failedFuture(new IllegalStateException(address + " cannot be downloaded: " + download
          .getError()));
    }
    return get(download.getDigest());
  }
}
