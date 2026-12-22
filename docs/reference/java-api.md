# Java API

The module `dev.cloudeko.orchestrator` plans and applies an application from Java. The commands of `cloudeko` use the
same API. Every call returns a Vert.x `Future`, and none blocks.

## Dependencies

The artifacts are in GitHub Packages, at `https://maven.pkg.github.com/cloudeko/*`, which needs a token to read. Add
a repository and a server with the id `github`, and a token that can read packages, to your `~/.m2/settings.xml`.

Add the orchestrator, the reader of `cloudeko.yaml`, and the provider of each section:

<!-- x-release-please-start-version -->
```xml
<dependency>
  <groupId>dev.cloudeko</groupId>
  <artifactId>cloudeko-orchestrator</artifactId>
  <version>0.1.1-SNAPSHOT</version>
</dependency>
<dependency>
  <groupId>dev.cloudeko</groupId>
  <artifactId>cloudeko-yaml</artifactId>
  <version>0.1.1-SNAPSHOT</version>
</dependency>
<dependency>
  <groupId>dev.cloudeko</groupId>
  <artifactId>cloudeko-runtime-artifacts</artifactId>
  <version>0.1.1-SNAPSHOT</version>
</dependency>
<dependency>
  <groupId>dev.cloudeko</groupId>
  <artifactId>cloudeko-runtime-kms</artifactId>
  <version>0.1.1-SNAPSHOT</version>
</dependency>
<dependency>
  <groupId>dev.cloudeko</groupId>
  <artifactId>cloudeko-runtime-local</artifactId>
  <version>0.1.1-SNAPSHOT</version>
</dependency>
<dependency>
  <groupId>dev.cloudeko</groupId>
  <artifactId>cloudeko-runtime-supervisor</artifactId>
  <version>0.1.1-SNAPSHOT</version>
</dependency>
```
<!-- x-release-please-end -->

In a named module, require the orchestrator and the reader:

```java
requires dev.cloudeko.orchestrator;
requires dev.cloudeko.yaml;
```

The orchestrator finds the providers with `java.util.ServiceLoader`. A plan fails when no provider owns a section that
the project uses.

## Orchestrator

`Orchestrator.create(OrchestratorOptions, Project)` returns the orchestrator of a project. It is a Vert.x
`Deployable`: deploy it, then call `getApplication()`. `ProjectReader.create(vertx).read(folder)` reads the project.

The three services run before the orchestrator starts. The launcher starts them for a project folder with any
command, such as `cloudeko status --env dev`, with their sockets in the runtime folder of the data folder,
`$XDG_RUNTIME_DIR/cloudeko/<ID>/`. `<ID>` is the first 8 hex digits of the SHA-256 of the data folder's path:

```sh
printf '%s' /home/anne/weather/.cloudeko | sha256sum | cut -c 1-8
```

```txt
376b885d
```

```java
String folder = "/home/anne/weather";
String data = folder + "/.cloudeko";
String runtime = "/run/user/1000/cloudeko/376b885d";
OrchestratorOptions options = new OrchestratorOptions()
    .setProjectFolder(folder)
    .setDataFolder(data)
    .setRuntimeFolder(runtime)
    .setSupervisorSocket(runtime + "/supervisor.sock")
    .setArtifactsSocket(runtime + "/artifacts.sock")
    .setKmsSocket(runtime + "/kms.sock");

Vertx vertx = Vertx.vertx();
Future<Orchestrator> deployed = ProjectReader.create(vertx).read(folder)
    .map(project -> Orchestrator.create(options, project))
    .compose(orchestrator -> vertx.deployVerticle(orchestrator).map(orchestrator));
```

| Option             | What it is                                                                 |
| ------------------ | -------------------------------------------------------------------------- |
| `projectFolder`    | The folder of `cloudeko.yaml`. Required                                    |
| `dataFolder`       | The folder of the state, the secrets, and the files of the workloads. Required |
| `runtimeFolder`    | The folder of the sockets and other runtime files, with the `runtime` folder of each workload. Required |
| `supervisorSocket` | The socket of `cloudeko-supervisor`. Required                              |
| `artifactsSocket`  | The socket of `cloudeko-artifacts`. Required                               |
| `kmsSocket`        | The socket of `cloudeko-kms`. Required                                     |
| `bundle`           | Whether the project folder is a bundle. Default: `false`                   |

Undeploying the orchestrator stops the watching of the live environments. It does not stop the workloads.

## Application

| Method               | What it does                                                                 |
| -------------------- | ---------------------------------------------------------------------------- |
| `getName()`          | Returns `name` of `cloudeko.yaml`                                            |
| `getVersion()`       | Returns `version` of `cloudeko.yaml`                                         |
| `getTargets()`       | Returns the targets                                                          |
| `validate()`         | Checks every environment on every target, and fails with the first error     |
| `environment(name)`  | Returns an environment. Throws `IllegalArgumentException` when there is none |
| `environments()`     | Returns every environment, in the order of `cloudeko.yaml`                   |
| `lock()`             | Downloads each URL once, and returns its digest. Fails in a bundle           |

## Environment

| Method                     | What it does                                                             |
| -------------------------- | ------------------------------------------------------------------------ |
| `getName()`, `getMode()`, `getTarget()` | Return the name, `LIVE` or `IMMUTABLE`, and the target on this machine |
| `getFolder()`              | Returns the project folder, or the folder of the bundle                  |
| `plan()`                   | Returns a new `PlanBuilder`                                              |
| `apply(plan)`              | Applies a plan of this environment, and returns the changes and the serial of the state |
| `progressHandler(handler)` | Adds a handler of the `Progress` of every later plan and apply           |
| `workload(name)`           | Returns a `Workload`                                                     |
| `workloads()`              | Returns the workloads in the state                                       |
| `secret(name)`             | Returns a `Secret`                                                       |
| `secrets()`                | Returns the names of the secrets that have a value                       |
| `updates()`                | Reads the update feed, and returns each package with its versions        |
| `files(address)`           | Returns the files that a resource in the state needs in a bundle         |
| `start()`                  | Starts every workload in the state that is not running                   |
| `stop()`                   | Stops every workload in the state, and keeps the state                   |

`apply` holds the lock of the state, and writes the state after each change. It fails when the serial of the state is
not the serial of the plan, when another apply holds the lock, and with the first change that fails.

Plan and apply the environment `dev`:

```java
deployed.compose(orchestrator -> {
  Environment dev = orchestrator.getApplication().environment("dev");
  return dev.plan().update().compose(dev::apply);
}).onSuccess(applied -> System.out.println("The state is at serial " + applied.getSerial()));
```

## PlanBuilder

| Method                    | What it does                                                               |
| ------------------------- | -------------------------------------------------------------------------- |
| `only(address)`           | Limits the plan to a resource and the resources that depend on it          |
| `replace(address)`        | Replaces a resource even when it has no change                             |
| `install(name, version)`  | Installs a version of a package from the update feed                       |
| `rollback(name)`          | Installs the version of a package before the installed one                 |
| `needed(addresses)`       | Limits the plan to some resources and the resources that they read         |
| `progressHandler(handler)` | Adds a handler of the `Progress` of this plan only                        |
| `update()`                | Plans the changes that bring each resource to what the project declares    |
| `destroy()`               | Plans the deletion of every resource                                       |

Install version `1.1.0` of the package `hello`:

```java
dev.plan().install("hello", "1.1.0").update().compose(dev::apply);
```

A `Plan` has its `serial`, `environment`, `target`, `changes` and `packages`. Each `ResourceChange` has its `action`
(`CREATE`, `UPDATE`, `REPLACE`, `RESTART` or `DELETE`), its `address`, the `reasons` that cause it, the keys `before`
and `after`, and the `unknownKeys` that are known only after an earlier change.

## Workload, WorkloadLogging and Secret

| Method                   | What it does                                                                  |
| ------------------------ | ----------------------------------------------------------------------------- |
| `Workload.status()`      | Returns the state, process ID, exit code and restarts that the supervisor reports |
| `Workload.start()`       | Starts the process with the keys of the last apply, without a plan           |
| `Workload.stop()`        | Stops the process, and keeps the state                                        |
| `Workload.restart()`     | Stops the process, then starts it again                                       |
| `Workload.logging()`     | Returns the lines of the workload, which the supervisor keeps                 |
| `WorkloadLogging.stdout()`, `stderr()` | Return the lines of one stream only                            |
| `last(lines)`            | Returns the last lines, oldest first                                          |
| `stream()`               | Returns a `ReadStream` of each next line, until the process ends              |
| `Secret.set(value)`      | Encrypts a value with `cloudeko-kms`, and stores it                           |
| `Secret.delete()`        | Deletes the value of the secret                                               |

Print the last 5 lines of `weather`:

```java
dev.workload("weather").logging().last(5)
    .onSuccess(lines -> lines.forEach(line -> System.out.println(line.getStream() + " " + line.getText())));
```

Set a secret from the console:

```java
dev.secret("favourites-password").set(Buffer.buffer(new String(System.console().readPassword())));
```

## Progress

`Progress` is a sealed interface. An environment sends these records to its progress handlers:

| Record                                             | When                                               |
| -------------------------------------------------- | -------------------------------------------------- |
| `PlanStarted(environment)`                         | A plan starts                                      |
| `ResourcePlanning(address)`                        | The plan of one resource starts                    |
| `ResourcePlanned(address, change, took)`           | One resource is planned. `change` is `null` when it has none |
| `PlanFinished(plan, took)`                         | The plan is complete                               |
| `ChangeStarted(change)`                            | An apply starts one change                         |
| `ChangeFinished(change, took, failure)`            | One change ends. `failure` is `null` when it succeeded |
| `ApplyFinished(result, took)`                      | An apply made every change                         |
| `OperationFailed(failure, took)`                   | A plan, an apply, or a check of a live environment failed. No event follows it |

A live environment sends the events of each plan and apply that a change of its files starts.

```java
dev.progressHandler(progress -> {
  switch (progress) {
    case Progress.ChangeFinished(ResourceChange change, Duration took, Throwable failure) when failure == null ->
        System.out.println(change.getAddress() + " " + change.getAction() + " in " + took.toMillis() + " ms");
    case Progress.OperationFailed(Throwable failure, Duration took) -> System.err.println(failure.getMessage());
    default -> {
    }
  }
});
```
