module dev.cloudeko.runtime.local {

  requires dev.cloudeko.runtime;
  requires static io.vertx.codegen.api;
  requires static io.vertx.codegen.json;

  exports dev.cloudeko.runtime.local;
  exports dev.cloudeko.runtime.local.impl to dev.cloudeko.runtime.local.tests;

  provides dev.cloudeko.runtime.ProviderFactory with dev.cloudeko.runtime.local.impl.BuildsProviderFactory;
}
