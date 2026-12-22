package dev.cloudeko.orchestrator.tests;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.DeleteRequest;
import dev.cloudeko.runtime.LoggingRequest;
import dev.cloudeko.runtime.PlanRequest;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.ProviderFactory;
import dev.cloudeko.runtime.ProviderOptions;
import dev.cloudeko.runtime.ReadRequest;
import dev.cloudeko.runtime.ReadResponse;
import dev.cloudeko.runtime.WorkloadProvider;
import dev.cloudeko.runtime.supervisor.WorkloadSpecification;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.workload.LogLine;
import dev.cloudeko.runtime.workload.WorkloadState;
import dev.cloudeko.runtime.workload.WorkloadStatus;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.streams.ReadStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

final class FakeWorkloadProvider implements WorkloadProvider<WorkloadSpecification, WorkloadStatus>,
    ProviderFactory<Workload, WorkloadSpecification, WorkloadStatus> {

  private final WorkloadType type = new WorkloadType();
  private final Map<ResourceAddress, WorkloadStatus> running = new ConcurrentHashMap<>();
  private final Map<ResourceAddress, List<LogLine>> written = new ConcurrentHashMap<>();
  private final List<LoggingRequest> requests = new CopyOnWriteArrayList<>();
  private final List<FakeLineStream> streams = new CopyOnWriteArrayList<>();
  private Vertx vertx;
  private long pid = 2000;

  @Override
  public WorkloadType getType() {
    return type;
  }

  @Override
  public FakeWorkloadProvider create(Vertx vertx, ProviderOptions options) {
    this.vertx = vertx;
    return this;
  }

  @Override
  public Future<PlanResponse<WorkloadStatus>> plan(PlanRequest<WorkloadSpecification, WorkloadStatus> request) {
    PlanResponse<WorkloadStatus> response = new PlanResponse<>();
    if (request.getPrior() == null) {
      return Future.succeededFuture(response.setAction(ChangeAction.CREATE).setStatus(new WorkloadStatus().setData(
          "/data/" + request.getAddress().getName()).setRuntime("/run/" + request.getAddress().getName())));
    }
    return Future.succeededFuture(request.getChangedKeys().isEmpty() ? response.setStatus(request.getPrior())
        : response.setAction(ChangeAction.REPLACE).setStatus(request.getPrior()));
  }

  @Override
  public Future<ApplyResponse<WorkloadStatus>> apply(ApplyRequest<WorkloadSpecification, WorkloadStatus> request) {
    WorkloadStatus status = new WorkloadStatus().setData("/data/" + request.getAddress().getName()).setRuntime("/run/"
        + request.getAddress().getName()).setStop("10s").setPid(pid++);
    running.put(request.getAddress(), status);
    return Future.succeededFuture(new ApplyResponse<WorkloadStatus>().setStatus(status));
  }

  @Override
  public Future<ReadResponse<WorkloadStatus>> read(ReadRequest<WorkloadStatus> request) {
    return Future.succeededFuture(new ReadResponse<WorkloadStatus>().setStatus(running.get(request.getAddress())));
  }

  @Override
  public Future<Void> delete(DeleteRequest<WorkloadStatus> request) {
    running.remove(request.getAddress());
    return Future.succeededFuture();
  }

  @Override
  public Future<WorkloadStatus> status(ResourceAddress address, WorkloadStatus attributes) {
    WorkloadStatus status = running.get(address);
    return Future.succeededFuture(status == null ? new WorkloadStatus().setState(WorkloadState.STOPPED)
        : new WorkloadStatus(status.toJson()).setState(WorkloadState.RUNNING));
  }

  @Override
  public Future<ReadStream<LogLine>> logging(LoggingRequest request) {
    requests.add(request);
    List<LogLine> lines = written.get(request.getAddress());
    if (lines == null) {
      return Future.failedFuture(new IllegalStateException(request.getAddress() + " has no logs, as it has not run."));
    }
    List<LogLine> kept = lines.stream().filter(line -> request.getStreams().contains(line.getStream())).toList();
    FakeLineStream stream = new FakeLineStream(vertx, kept.subList(Math.max(0, kept.size() - request.getLastLines()),
        kept.size()), request.isFollowed());
    streams.add(stream);
    return Future.succeededFuture(stream);
  }

  FakeWorkloadProvider write(String workload, List<LogLine> lines) {
    written.computeIfAbsent(new ResourceAddress("workloads", workload), _ -> new ArrayList<>()).addAll(lines);
    return this;
  }

  List<LoggingRequest> getRequests() {
    return requests;
  }

  List<FakeLineStream> getStreams() {
    return streams;
  }
}
