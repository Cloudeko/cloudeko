module dev.cloudeko.runtime.artifacts {

  requires com.google.protobuf;
  requires dev.cloudeko.artifacts.api;
  requires dev.cloudeko.runtime;
  requires io.vertx.grpc.client;
  requires io.vertx.grpc.common;
  requires static io.vertx.codegen.api;
  requires static io.vertx.codegen.json;

  exports dev.cloudeko.runtime.artifacts;
  exports dev.cloudeko.runtime.artifacts.impl to dev.cloudeko.runtime.artifacts.tests;

  provides dev.cloudeko.runtime.ProviderFactory with
      dev.cloudeko.runtime.artifacts.impl.ArtifactsProviderFactory;
}
