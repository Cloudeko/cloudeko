package dev.cloudeko.runtime.artifacts.impl;

import dev.cloudeko.artifacts.api.v1.ArtifactServiceGrpcClient;
import dev.cloudeko.artifacts.api.v1.DeleteReferenceRequest;
import dev.cloudeko.artifacts.api.v1.ListReferencesRequest;
import dev.cloudeko.artifacts.api.v1.PruneRequest;
import dev.cloudeko.common.FileSet;
import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.resource.Artifact;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.DeleteRequest;
import dev.cloudeko.runtime.LockRequest;
import dev.cloudeko.runtime.PackRequest;
import dev.cloudeko.runtime.PlanRequest;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.Provider;
import dev.cloudeko.runtime.ProviderOptions;
import dev.cloudeko.runtime.ReadRequest;
import dev.cloudeko.runtime.ReadResponse;
import dev.cloudeko.runtime.ResourceLocker;
import dev.cloudeko.runtime.ResourcePacker;
import dev.cloudeko.runtime.SourceWatcher;
import dev.cloudeko.runtime.artifacts.ArtifactSpecification;
import dev.cloudeko.runtime.artifacts.ArtifactStatus;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

public final class ArtifactsProvider implements Provider<Artifact, ArtifactSpecification, ArtifactStatus>,
    SourceWatcher<ArtifactSpecification>, ResourceLocker<ArtifactSpecification>,
    ResourcePacker<ArtifactSpecification, ArtifactStatus> {

  private final ArtifactServiceGrpcClient artifacts;
  private final Vertx vertx;
  private final ArtifactDownloader downloader;
  private final FileSet files;
  private final ProviderOptions options;
  private final SourceLocator locator;

  ArtifactsProvider(ArtifactServiceGrpcClient artifacts, Vertx vertx, ProviderOptions options) {
    this.artifacts = artifacts;
    this.vertx = vertx;
    this.downloader = new ArtifactDownloader(artifacts, vertx.fileSystem());
    this.files = FileSet.create(vertx);
    this.options = options;
    this.locator = new SourceLocator(options, vertx.fileSystem());
  }

  @Override
  public ArtifactType getType() {
    return new ArtifactType();
  }

  @Override
  public Future<String> fingerprint(ArtifactSpecification specification) {
    if (specification.getPath() == null) {
      return Future.succeededFuture();
    }
    Path path = Path.of(locator.project(specification.getPath()));
    return vertx.fileSystem().props(path.toString()).compose(properties -> properties.isDirectory()
        ? files.list(path.toString(), List.of("**")).compose(listed -> files.fingerprint(path.toString(), listed))
        : files.fingerprint(path.getParent().toString(), List.of(path.getFileName().toString())));
  }

  @Override
  public Future<ArtifactLock> lock(LockRequest<ArtifactSpecification> request) {
    String url = request.getSpecification().getUrl();
    if (request.getUnknownKeys().contains("url")) {
      return Future.failedFuture(new IllegalArgumentException(request.getAddress() + " cannot be locked: its url "
          + "reads a value that is known only after apply."));
    }
    ArtifactLock locked = new ArtifactLock();
    if (url == null) {
      return Future.succeededFuture(locked);
    }
    return downloader.download(request.getAddress(), locator.unchecked(url)).map(artifact -> locked.put(url, artifact
        .getDigest()));
  }

  @Override
  public Future<PlanResponse<ArtifactStatus>> plan(PlanRequest<ArtifactSpecification, ArtifactStatus> request) {
    ArtifactSpecification keys = request.getSpecification();
    if (keys.getUrl() == null && keys.getPath() == null) {
      return Future.succeededFuture(respond(request, _ -> false, new ArtifactStatus()));
    }
    Future<String> digest = keys.getUrl() == null ? Future.succeededFuture()
        : locator.digest(request.getAddress(), keys.getUrl());
    Future<Boolean> local = digest.compose(sha256 -> locator.isLocal(keys, sha256));
    Future<ArtifactStatus> downloaded = local.compose(isLocal -> isLocal ? download(request.getAddress(), keys, List
        .of()) : Future.succeededFuture());
    return downloaded.map(status -> local.result() ? respond(request, prior -> status.toJson().equals(prior.toJson()),
        status) : respond(request, prior -> digest.result().equals(prior.getDigest()), new ArtifactStatus()));
  }

  private PlanResponse<ArtifactStatus> respond(PlanRequest<ArtifactSpecification, ArtifactStatus> request,
      Predicate<ArtifactStatus> isSame, ArtifactStatus planned) {
    ArtifactStatus prior = request.getPrior();
    if (prior != null && request.getChangedKeys().isEmpty() && isSame.test(prior)) {
      return new PlanResponse<ArtifactStatus>().setStatus(prior);
    }
    return new PlanResponse<ArtifactStatus>().setAction(prior == null ? ChangeAction.CREATE : ChangeAction.UPDATE)
        .setStatus(planned);
  }

  @Override
  public Future<ApplyResponse<ArtifactStatus>> apply(ApplyRequest<ArtifactSpecification, ArtifactStatus> request) {
    return download(request.getAddress(), request.getSpecification(), List.of(reference(request.getAddress()))).map(
        status -> new ApplyResponse<ArtifactStatus>().setStatus(status));
  }

  @Override
  public Future<ReadResponse<ArtifactStatus>> read(ReadRequest<ArtifactStatus> request) {
    String reference = reference(request.getAddress());
    String digest = request.getPrior().getDigest();
    return artifacts.listReferences(ListReferencesRequest.newBuilder().setPrefix(reference).build()).map(
        listed -> new ReadResponse<ArtifactStatus>().setStatus(listed.getReferencesList().stream().anyMatch(
            found -> found.getName().equals(reference) && found.getDigest().equals(digest)) ? request.getPrior()
                : null));
  }

  @Override
  public Future<Void> delete(DeleteRequest<ArtifactStatus> request) {
    Future<Void> deleted = artifacts.deleteReference(DeleteReferenceRequest.newBuilder()
        .setName(reference(request.getAddress()))
        .build()).mapEmpty();
    return request.isDestroyed() ? deleted
        : deleted.compose(_ -> artifacts.prune(PruneRequest.getDefaultInstance())).mapEmpty();
  }

  @Override
  public Future<Map<String, String>> pack(PackRequest<ArtifactSpecification, ArtifactStatus> request) {
    ArtifactSpecification keys = request.getSpecification();
    if (keys.getUrl() != null) {
      Future<String> digest = locator.digest(request.getAddress(), keys.getUrl());
      return digest.compose(_ -> downloader.get(request.getStatus().getDigest())).map(artifact -> Map.of(locator
          .bundled(digest.result()), artifact.getFolder()));
    }
    Path project = Path.of(locator.project("."));
    Path path = Path.of(locator.project(keys.getPath()));
    if (!path.startsWith(project)) {
      return Future.failedFuture(new IllegalArgumentException(request.getAddress() + " reads " + keys.getPath()
          + ", outside the project folder, so a bundle cannot hold it."));
    }
    return Future.succeededFuture(Map.of(project.relativize(path).toString().replace('\\', '/'), path.toString()));
  }

  private String reference(ResourceAddress address) {
    return options.getApplication() + "/" + options.getEnvironment() + "/" + address.getName();
  }

  private Future<ArtifactStatus> download(ResourceAddress address, ArtifactSpecification keys,
      List<String> references) {
    int strip = keys.getStrip() == null ? 0 : keys.getStrip();
    Future<dev.cloudeko.artifacts.api.v1.Artifact> artifact = locator.source(address, keys).compose(
        request -> downloader.download(address, request.addAllReferences(references).build()));
    return artifact.compose(downloaded -> downloader.strip(address, downloaded.getFolder(), strip, strip)).map(
        folder -> new ArtifactStatus().setDir(folder).setDigest(artifact.result().getDigest()));
  }
}
