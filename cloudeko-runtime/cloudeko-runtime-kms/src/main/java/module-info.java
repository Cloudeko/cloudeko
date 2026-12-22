module dev.cloudeko.runtime.kms {

  requires com.google.protobuf;
  requires dev.cloudeko.runtime;
  requires dev.cloudeko.kms.api;
  requires io.vertx.grpc.client;
  requires io.vertx.grpc.common;
  requires static io.vertx.codegen.api;
  requires static io.vertx.codegen.json;

  exports dev.cloudeko.runtime.kms;
  exports dev.cloudeko.runtime.kms.impl to dev.cloudeko.runtime.kms.tests;

  provides dev.cloudeko.runtime.ProviderFactory with dev.cloudeko.runtime.kms.impl.SecretsProviderFactory;
}
