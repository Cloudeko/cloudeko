# Orchestrator service

`cloudeko serve` serves `cloudeko.v1.OrchestratorService` for every environment of the data folder, over gRPC and
HTTP/JSON, on the Unix domain socket `<RUNTIME>/cloudeko.sock`, in the runtime folder of the data folder. A program
of the application calls it to list, install and roll back updates while no command runs. An install runs in the
orchestrator, not in the program that requests it, because the install can replace the process of that program.

The service has no authentication. Every program that can connect to the socket can call it. The protocol is in
[orchestrator.proto](../../cloudeko-server/proto/cloudeko/v1/orchestrator.proto).

## Calls

| Call             | HTTP                                                          | What it does                                                    |
| ---------------- | ------------------------------------------------------------- | --------------------------------------------------------------- |
| `ListUpdates`    | `GET /v1/environments/{environment}/updates`                  | Lists each package with its installed version and the newer versions in the feed |
| `PlanUpdate`     | `POST /v1/environments/{environment}/updates/{name}:plan`     | Returns the changes that installing a version would make        |
| `InstallUpdate`  | `POST /v1/environments/{environment}/updates/{name}:install`  | Starts installing a version, and returns its operation          |
| `RollbackUpdate` | `POST /v1/environments/{environment}/updates/{name}:rollback` | Starts installing the version before the installed one, and returns its operation |
| `GetOperation`   | `GET /v1/environments/{environment}/operations/{id}`          | Returns an operation that the service started in the environment |

Every call names its environment, one of the environments in `cloudeko.yaml`, in the field `environment`, and over
HTTP in the path. A call to an environment that the project does not have fails with `NOT_FOUND`.

## ListUpdates

```sh
curl -s --unix-socket <RUNTIME>/cloudeko.sock -H "Content-Type: application/json" \
  http://localhost/v1/environments/production/updates
```

```json
{"packages":[{"name":"hello","installedVersion":"1.1.0","versions":[{"version":"1.2.0","notes":"A warmer greeting","digests":{"linux-x64":"sha256:37461de7b7ca7901e446c9708046858c61c70e1b6a6d69befee3cc99c9d7598d"}}]}]}
```

| Field                         | What it is                                                                     |
| ----------------------------- | ------------------------------------------------------------------------------ |
| `packages[].name`             | The name of the package in `updates.packages`                                  |
| `packages[].installedVersion` | The installed version, or empty when the environment installed no version from the feed |
| `packages[].versions`         | The versions newer than the installed one, newest first. Every version when none is installed |
| `versions[].version`          | The version                                                                    |
| `versions[].notes`            | The notes of the version, or empty                                             |
| `versions[].digests`          | The SHA-256 digest of the file of the version for each target, such as `linux-x64` |

## PlanUpdate

| Field         | What it is                                   |
| ------------- | -------------------------------------------- |
| `environment` | The environment, from the path. Required     |
| `name`        | The package, from the path. Required         |
| `version`     | The version to install. Required             |

```sh
curl -s --unix-socket <RUNTIME>/cloudeko.sock -H "Content-Type: application/json" \
  -X POST http://localhost/v1/environments/production/updates/hello:plan -d '{"version": "1.2.0"}'
```

```json
{"changes":[{"action":"update","address":"artifacts.hello","reasons":["url"]},{"action":"replace","address":"workloads.hello","reasons":["dir"]}]}
```

Each change has its `action`, which is `create`, `update`, `replace`, `restart` or `delete`, its `address`, and the
`reasons`: the keys that cause it, or the workloads whose replacement restarts it.

## InstallUpdate and RollbackUpdate

`InstallUpdate` accepts `environment`, `name` and `version` as `PlanUpdate` does. `RollbackUpdate` accepts
`environment` and `name` only. Both return
an operation at once, and the operation keeps running after the call:

```sh
curl -s --unix-socket <RUNTIME>/cloudeko.sock -H "Content-Type: application/json" \
  -X POST http://localhost/v1/environments/staging/updates/hello:install -d '{"version": "1.2.0"}'
```

```json
{"id":"0d54d428-db80-4469-8487-6b405f064106","state":"OPERATION_STATE_RUNNING"}
```

## GetOperation

```sh
curl -s --unix-socket <RUNTIME>/cloudeko.sock -H "Content-Type: application/json" \
  http://localhost/v1/environments/staging/operations/0d54d428-db80-4469-8487-6b405f064106
```

```json
{"id":"0d54d428-db80-4469-8487-6b405f064106","state":"OPERATION_STATE_SUCCEEDED"}
```

Each environment has its own operations. The same ID in another environment is `NOT_FOUND`:

```json
{"code":5,"message":"The service started no operation '0d54d428-db80-4469-8487-6b405f064106' in production.","details":[]}
```

| Field      | What it is                                                                    |
| ---------- | ----------------------------------------------------------------------------- |
| `id`       | The ID of the operation                                                       |
| `state`    | `OPERATION_STATE_RUNNING`, `OPERATION_STATE_SUCCEEDED` or `OPERATION_STATE_FAILED` |
| `resource` | The resource that the operation applies, or empty between resources           |
| `error`    | Why the operation failed, or empty unless it failed                           |

The service keeps its operations in memory. A new `serve` starts with none.

## Errors

A failed call returns a gRPC status. Over HTTP, the body has the code and the message:

```json
{"code":5,"message":"The project has no environment qa.","details":[]}
```

| Code                     | HTTP status | When                                                                   |
| ------------------------ | ----------- | ---------------------------------------------------------------------- |
| `INVALID_ARGUMENT` (`3`) | `400`       | `environment`, `name` or `version` is empty                            |
| `NOT_FOUND` (`5`)        | `404`       | The project has no such environment or package, the feed has no such version, or the service started no such operation in the environment |
| `FAILED_PRECONDITION` (`9`) | `400`    | The project has no `updates`, or the environment keeps no earlier version to roll back to |
| `UNAVAILABLE` (`14`)     | `503`       | The feed cannot be read, or its signature does not match the key        |
