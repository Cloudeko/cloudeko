package dev.cloudeko.server.impl;

import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.server.api.v1.ListUpdatesRequest;
import dev.cloudeko.server.api.v1.ListUpdatesResponse;
import dev.cloudeko.server.api.v1.Package;
import dev.cloudeko.server.api.v1.PackageVersion;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.GrpcServerResponse;

final class ListUpdatesHandler extends OrchestratorHandler<ListUpdatesRequest, ListUpdatesResponse> {

  private final Application application;

  ListUpdatesHandler(Application application) {
    this.application = application;
  }

  @Override
  public void handle(GrpcServerRequest<ListUpdatesRequest, ListUpdatesResponse> request) {
    GrpcServerResponse<ListUpdatesRequest, ListUpdatesResponse> response = request.response();
    request.handler(list -> findEnvironment(application, list.getEnvironment()).updates()
        .map(packages -> ListUpdatesResponse.newBuilder().addAllPackages(packages.stream().map(this::toPackage)
            .toList()).build())
        .onSuccess(response::end)
        .onFailure(failure -> fail(response, failure)));
  }

  private Package toPackage(dev.cloudeko.update.Package listed) {
    return Package.newBuilder()
        .setName(listed.getName())
        .setInstalledVersion(listed.getInstalled() == null ? "" : listed.getInstalled())
        .addAllVersions(listed.findNewerVersions().stream()
            .map(version -> PackageVersion.newBuilder()
                .setVersion(version.getVersion())
                .setNotes(version.getNotes() == null ? "" : version.getNotes())
                .putAllDigests(version.getDigests())
                .build())
            .toList())
        .build();
  }
}
