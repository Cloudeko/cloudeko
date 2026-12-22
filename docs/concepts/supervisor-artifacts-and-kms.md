# Supervisor, artifacts and kms

`cloudeko` plans and applies, and three services do the work. Each service is a separate project with its own
releases, and knows nothing of `cloudeko`. `cloudeko` calls each one only through its public gRPC API, on a Unix domain
socket in the runtime folder of the data folder:

| Service                                                                  | Socket                      | What `cloudeko` uses it for                    |
| ------------------------------------------------------------------------ | --------------------------- | ---------------------------------------------- |
| [cloudeko-supervisor](https://github.com/Cloudeko/cloudeko-supervisor) | `<RUNTIME>/supervisor.sock` | Runs the workloads, and keeps their log lines  |
| [cloudeko-artifacts](https://github.com/Cloudeko/cloudeko-artifacts)   | `<RUNTIME>/artifacts.sock`  | Downloads and keeps the files of the artifacts |
| [cloudeko-kms](https://github.com/Cloudeko/cloudeko-kms)               | `<RUNTIME>/kms.sock`        | Encrypts the keys of the secrets and the state |

A Unix domain socket path can be at most 106 bytes, and the data folder of a project can be deeper than that allows.
So the sockets are in the runtime folder, `$XDG_RUNTIME_DIR/cloudeko/<ID>/` on Linux, which the launcher works out
from the path of the data folder. For where it is on each system, refer to
[Command](../reference/command.md#the-launcher).

A release folder of `cloudeko` has the binaries of the three services in `bin/`, at the versions that `cloudeko` is
tested with. A bundle copies them. Every environment of the data folder shares the three services and their sockets.

## How they start

The launcher starts `cloudeko-supervisor` for the data folder, when none runs. The supervisor starts the other two
services, as `<DATA>/services.yaml` lists them with their sockets in the runtime folder, and starts each one again
when it exits. Each service keeps its data in
its own folder: `<DATA>/supervisor/`, `<DATA>/artifacts/` and `<DATA>/kms/`.

The supervisor keeps running after each command, with the services and the workloads. `cloudeko shutdown` stops it,
and with it everything it runs. The log of the supervisor is `<DATA>/supervisor.log`, and its process ID is in
`<DATA>/supervisor.pid`.

## cloudeko-supervisor

Each workload is a process of the supervisor, with the ID `<APPLICATION>/<ENVIRONMENT>/<NAME>`, such as
`weather/dev/frontend`, so the same workload of two environments is two processes. A
workload with `run: always` has the restart policy `always`, so the supervisor starts it again when it exits. A
workload with `run: once` has the restart policy `never`.

`cloudeko status` and `cloudeko logs` read the state and the log lines of each process from the supervisor. The
workloads keep running when a command ends, until a `stop`, a `destroy` or `cloudeko shutdown`. Only `cloudeko dev`
stops them when it ends.

`cloudeko serve` runs the orchestrator of every environment as the process `cloudeko-serve` of the supervisor.

## cloudeko-artifacts

An artifact with a `url` is a download from that URL, which the service checks against the digest in
`cloudeko.lock`, or in the update feed for a version that an update installs. An artifact with a `path` is a copy of
that file or folder. In a bundle, an artifact is a copy from the bundle, unless the bundle does not have the file of
its URL, such as a version that an update installs.

The service unpacks an archive, and keeps the files read-only in
`<DATA>/artifacts/sha256/<HEX>/files`. That folder is the attribute `dir` of the artifact. The service keeps the files
while a reference to them exists. `cloudeko` names the reference of each artifact
`<APPLICATION>/<ENVIRONMENT>/<NAME>`, and deletes it when it deletes the artifact. The environments of a data folder
share the downloads, and a file stays while any environment refers to it.

## cloudeko-kms

The service has one key, which never leaves it. `cloudeko` uses it for envelope encryption:

- `<DATA>/environments/<ENVIRONMENT>/secrets.json` has the value of each secret of the environment, encrypted with
  AES-256-GCM with a data key of its own. The file has that data key encrypted by the service. The name of the secret is
  part of the authenticated data, so a value cannot be moved to another secret.
- `<DATA>/environments/<ENVIRONMENT>/digest-key.json` has the key of the digests in the state of the environment,
  encrypted by the service.

To read a value, `cloudeko` asks the service to decrypt its data key. Without the data folder of `cloudeko-kms`, no
secret can be read again.
