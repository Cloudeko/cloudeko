module dev.cloudeko.runtime.supervisor {

  requires com.google.protobuf;
  requires dev.cloudeko.runtime;
  requires dev.cloudeko.supervisor.api;
  requires io.vertx.grpc.client;
  requires io.vertx.grpc.common;
  requires static io.vertx.codegen.api;
  requires static io.vertx.codegen.json;

  exports dev.cloudeko.runtime.supervisor;
  exports dev.cloudeko.runtime.supervisor.impl to dev.cloudeko.runtime.supervisor.tests;

  provides dev.cloudeko.runtime.ProviderFactory with
      dev.cloudeko.runtime.supervisor.impl.SupervisorWorkloadProviderFactory;
}
