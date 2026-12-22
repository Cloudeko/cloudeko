package dev.cloudeko.runtime.artifacts.impl;

import dev.cloudeko.artifacts.api.v1.HttpSource;
import dev.cloudeko.artifacts.api.v1.PathSource;
import dev.cloudeko.artifacts.api.v1.StartDownloadRequest;
import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.runtime.ProviderOptions;
import dev.cloudeko.runtime.artifacts.ArtifactSpecification;
import io.vertx.core.Future;
import io.vertx.core.file.FileSystem;
import java.nio.file.Path;

final class SourceLocator {

  private final ProviderOptions options;
  private final FileSystem fileSystem;
  private final ArtifactLock lock;

  SourceLocator(ProviderOptions options, FileSystem fileSystem) {
    this.options = options;
    this.fileSystem = fileSystem;
    this.lock = options.getArtifactLock();
  }

  String project(String path) {
    return Path.of(options.getProjectFolder()).toAbsolutePath().resolve(path).normalize().toString();
  }

  Future<Boolean> isLocal(ArtifactSpecification keys, String digest) {
    if (keys.getPath() != null) {
      return Future.succeededFuture(true);
    }
    return options.isBundle() ? fileSystem.exists(project(bundled(digest))) : Future.succeededFuture(false);
  }

  Future<String> digest(ResourceAddress address, String url) {
    String digest = lock.get(url);
    if (digest == null) {
      return Future.failedFuture(new IllegalStateException("cloudeko.lock has no sha256 of " + url + ", which "
          + address + " downloads. Run cloudeko lock."));
    }
    return Future.succeededFuture(digest);
  }

  String bundled(String digest) {
    return "artifacts/sha256/" + digest.substring(digest.indexOf(':') + 1);
  }

  Future<StartDownloadRequest.Builder> source(ResourceAddress address, ArtifactSpecification keys) {
    if (keys.getPath() != null) {
      return Future.succeededFuture(StartDownloadRequest.newBuilder().setPath(PathSource.newBuilder().setPath(project(
          keys.getPath()))));
    }
    Future<String> digest = digest(address, keys.getUrl());
    return digest.compose(sha256 -> isLocal(keys, sha256)).map(isBundled -> isBundled
        ? StartDownloadRequest.newBuilder().setPath(PathSource.newBuilder().setPath(project(bundled(digest.result()))))
        : StartDownloadRequest.newBuilder().setHttp(HttpSource.newBuilder().addUrls(keys.getUrl()).setChecksum(digest
            .result())));
  }

  StartDownloadRequest unchecked(String url) {
    return StartDownloadRequest.newBuilder().setHttp(HttpSource.newBuilder().addUrls(url)).build();
  }
}
