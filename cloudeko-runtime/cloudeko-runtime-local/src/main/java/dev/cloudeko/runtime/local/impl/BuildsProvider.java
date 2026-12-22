package dev.cloudeko.runtime.local.impl;

import dev.cloudeko.common.ContentDigest;
import dev.cloudeko.common.FileSet;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.resource.Build;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.CommandPath;
import dev.cloudeko.runtime.DeleteRequest;
import dev.cloudeko.runtime.PackRequest;
import dev.cloudeko.runtime.PlanRequest;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.Provider;
import dev.cloudeko.runtime.ReadRequest;
import dev.cloudeko.runtime.ReadResponse;
import dev.cloudeko.runtime.ResourcePacker;
import dev.cloudeko.runtime.SourceWatcher;
import dev.cloudeko.runtime.local.BuildSpecification;
import dev.cloudeko.runtime.local.BuildStatus;
import dev.cloudeko.runtime.local.BuildType;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.json.JsonObject;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Stream;

public final class BuildsProvider implements Provider<Build, BuildSpecification, BuildStatus>,
    SourceWatcher<BuildSpecification>, ResourcePacker<BuildSpecification, BuildStatus> {

  private final Vertx vertx;
  private final FileSet files;
  private final ContentDigest contentDigest;
  private final BuildFileLister fileLister;
  private final BuildCache cache;
  private final BuildRun buildRun;
  private final BuildFolder buildFolder;
  private final boolean isBundle;

  BuildsProvider(Vertx vertx, String projectFolder, String dataFolder, String environmentFolder, boolean isBundle) {
    this.vertx = vertx;
    this.files = FileSet.create(vertx);
    this.contentDigest = ContentDigest.create(vertx);
    LocalProcess localProcess = new LocalProcess(vertx);
    this.fileLister = new BuildFileLister(vertx, files, localProcess);
    this.cache = new BuildCache(vertx, files, dataFolder);
    this.buildRun = new BuildRun(vertx, localProcess, new CommandPath(vertx), environmentFolder + "/builds");
    this.buildFolder = new BuildFolder(projectFolder);
    this.isBundle = isBundle;
  }

  @Override
  public BuildType getType() {
    return new BuildType();
  }

  @Override
  public Future<PlanResponse<BuildStatus>> plan(PlanRequest<BuildSpecification, BuildStatus> request) {
    BuildSpecification keys = request.getSpecification();
    if (!isKnown(keys)) {
      return Future.succeededFuture(changed(request, new BuildStatus()));
    }
    String directory = buildFolder.resolve(keys);
    if (isBundle) {
      return digestOutputs(request.getAddress(), directory, keys).map(digest -> respond(request, new BuildStatus().setDir(
          directory).setDigest(digest), BuildStatus::getDigest));
    }
    Future<String> key = key(directory, keys, request.getKeyDigests());
    return key.compose(cache::find).map(run -> respond(request, status(request.getPrior(), key.result(), run == null
        ? null
        : run.getString("digest")), BuildStatus::getKey));
  }

  @Override
  public Future<ApplyResponse<BuildStatus>> apply(ApplyRequest<BuildSpecification, BuildStatus> request) {
    BuildSpecification keys = request.getSpecification();
    String directory = buildFolder.resolve(keys);
    if (isBundle) {
      return digestOutputs(request.getAddress(), directory, keys).map(digest -> new ApplyResponse<BuildStatus>()
          .setStatus(new BuildStatus().setDir(directory).setDigest(digest)));
    }
    Future<String> key = key(directory, keys, request.getKeyDigests());
    Future<JsonObject> kept = key.compose(cache::find);
    Future<String> digest = kept.compose(run -> run == null ? build(request.getAddress(), directory, keys, key.result())
        : Future.succeededFuture(run.getString("digest")));
    return digest.map(made -> new ApplyResponse<BuildStatus>().setStatus(status(request.getPrior(), key.result(),
        made)));
  }

  @Override
  public Future<ReadResponse<BuildStatus>> read(ReadRequest<BuildStatus> request) {
    return vertx.fileSystem().exists(request.getPrior().getDir()).map(exists -> new ReadResponse<BuildStatus>()
        .setStatus(exists ? request.getPrior() : null));
  }

  @Override
  public Future<Void> delete(DeleteRequest<BuildStatus> request) {
    return request.isDestroyed() ? cache.delete(request.getAddress()).compose(_ -> buildRun.deleteLog(request
        .getAddress())) : Future.succeededFuture();
  }

  @Override
  public Future<String> fingerprint(BuildSpecification specification) {
    if (isBundle || !isKnown(specification)) {
      return Future.succeededFuture();
    }
    String directory = buildFolder.resolve(specification);
    return fileLister.listInputs(directory, specification.getInputs()).compose(inputs -> files.fingerprint(directory,
        inputs));
  }

  @Override
  public Future<Map<String, String>> pack(PackRequest<BuildSpecification, BuildStatus> request) {
    BuildSpecification keys = request.getSpecification();
    String entry = request.getStatus().getDir();
    return fileLister.listOutputs(request.getAddress(), entry, keys.getOutputs()).compose(outputs -> buildFolder.pack(
        request.getAddress(), buildFolder.resolve(keys), entry, outputs));
  }

  private Future<String> build(ResourceAddress address, String directory, BuildSpecification keys, String key) {
    Future<List<String>> outputs = buildRun.run(address, directory, keys)
        .compose(_ -> fileLister.listOutputs(address, directory,
            keys.getOutputs()));
    Future<String> digest = outputs.compose(made -> contentDigest.digest(directory, made));
    return digest.compose(made -> cache.keep(address, key, directory, outputs.result(), made)).map(_ -> digest.result());
  }

  private Future<String> key(String directory, BuildSpecification keys,
      Map<String, String> keyDigests) {
    return fileLister.listInputs(directory, keys.getInputs())
        .compose(inputs -> contentDigest.digest(directory, inputs))
        .map(inputs -> contentDigest.digest(Buffer.buffer(new JsonObject().put("keys", new JsonObject(new TreeMap<>(
            keyDigests))).put("inputs", inputs).encode())));
  }

  private Future<String> digestOutputs(ResourceAddress address, String directory, BuildSpecification keys) {
    return fileLister.listOutputs(address, directory, keys.getOutputs())
        .compose(outputs -> contentDigest.digest(directory, outputs));
  }

  private BuildStatus status(BuildStatus prior, String key, String digest) {
    boolean isSame = prior != null && digest != null && digest.equals(prior.getDigest());
    return new BuildStatus().setDir(isSame ? prior.getDir() : cache.entry(key)).setKey(key).setDigest(digest);
  }

  private boolean isKnown(BuildSpecification keys) {
    return Stream.of(keys.getDir(), keys.getCommand(), keys.getPath(), keys.getEnv(), keys.getInputs(), keys
        .getOutputs()).allMatch(Objects::nonNull);
  }

  private PlanResponse<BuildStatus> respond(PlanRequest<BuildSpecification, BuildStatus> request, BuildStatus planned,
      Function<BuildStatus, String> compared) {
    BuildStatus prior = request.getPrior();
    return prior != null && compared.apply(planned).equals(compared.apply(prior)) ? unchanged(request)
        : changed(request, planned);
  }

  private PlanResponse<BuildStatus> unchanged(PlanRequest<BuildSpecification, BuildStatus> request) {
    return new PlanResponse<BuildStatus>().setStatus(request.getPrior());
  }

  private PlanResponse<BuildStatus> changed(PlanRequest<BuildSpecification, BuildStatus> request,
      BuildStatus status) {
    ChangeAction change = request.getPrior() == null ? ChangeAction.CREATE : ChangeAction.UPDATE;
    return new PlanResponse<BuildStatus>().setAction(change).setStatus(status);
  }
}
