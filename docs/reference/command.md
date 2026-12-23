# Command

```sh
cloudeko [--project <PROJECT>] <COMMAND> [<OPTIONS>]
```

`cloudeko` is the launcher in the release folder, `cloudeko.ps1` on Windows. It runs the native binary
`bin/cloudeko` with the project, the data folder, the runtime folder, and the sockets of the three services. Each
command prints its help with `--help`.

## The launcher

The launcher finds the project and the data folder:

| Where the launcher is                    | Project folder                              | Data folder          |
| ---------------------------------------- | ------------------------------------------- | -------------------- |
| In a bundle, next to its `cloudeko.yaml` | The folder of the bundle                    | `data/` of the bundle |
| In a release folder                      | The folder of `--project`, or the current folder | `.cloudeko/` of the project |

The sockets are not in the data folder, whose path can be too long for one. They are in the runtime folder of the
data folder, which the launcher works out:

| System  | Runtime folder                                                                                     |
| ------- | -------------------------------------------------------------------------------------------------- |
| Linux   | `$XDG_RUNTIME_DIR/cloudeko/<ID>/`, or `/tmp/cloudeko-<UID>/<ID>/` when `XDG_RUNTIME_DIR` is not set |
| Windows | `%LOCALAPPDATA%\cloudeko\<ID>\`, or `%TEMP%\cloudeko\<ID>\` when a socket path in the first would be too long |

`<ID>` is the first 8 hex digits of the SHA-256 of the absolute path of the data folder, so each project and each
bundle has its own runtime folder, and the same one each time. It holds the sockets of the three services,
`cloudeko.sock` of `serve`, and `<ENVIRONMENT>/<WORKLOAD>/`, the `runtime` folder of each workload. The data, the state,
the downloads, the build cache and `supervisor.pid` stay in the data folder.

When no supervisor runs for the data folder, the launcher starts `cloudeko-supervisor`, which starts `cloudeko-kms` and
`cloudeko-artifacts`. `validate` and `update list` read only the project, the state and the update feed, so they start
no services. The launcher prints on the standard error stream:

```txt
Starting the services of <PROJECT>/.cloudeko... ready in 0.1s
```

`<PROJECT>` is the project folder in the examples of this page, and `<RUNTIME>` its runtime folder.

The supervisor keeps running after the command, with the workloads, until `cloudeko shutdown`.

| Option                  | What it is                                                                 |
| ----------------------- | -------------------------------------------------------------------------- |
| `--project <PROJECT>`   | The folder of `cloudeko.yaml`. Not allowed in a bundle                     |

The launcher sets `--data`, `--runtime`, `--supervisor-socket`, `--artifacts-socket`, `--kms-socket` and
`--distribution` itself, before the command, and fails when the command line gives one of them. To give them
yourself, run `bin/cloudeko`.

A Unix domain socket path can be at most 106 bytes. The runtime folder keeps the sockets short however deep the
project or the bundle is. Before it starts the services, the launcher still checks the path of each of their sockets,
and fails when one is longer, such as when `XDG_RUNTIME_DIR` is a long path:

```txt
The socket path /run/user/1000/a-runtime-folder-whose-path-is-far-too-long-for-the-sockets-of-the-services/cloudeko/65d8daf7/supervisor.sock is 124 bytes long, and a Unix domain socket path can be at most 106 bytes.
```

`plan` and `apply` check the socket of each `ready: {socket: ...}` once its path is known, and `serve` checks its own
socket, the same way. A workload keeps its sockets short by putting them in `${self.runtime}`.

### cloudeko shutdown

```sh
cloudeko shutdown
```

Stops the supervisor of the data folder, and with it every workload, `cloudeko-kms` and `cloudeko-artifacts`. The
state, the secrets, and the downloads stay. It prints one of these lines, and exits with `0`:

```txt
Stopped the supervisor of <PROJECT>/.cloudeko.
No supervisor runs for <PROJECT>/.cloudeko.
```

### Launcher errors

The launcher prints an error to the standard error stream and exits with `1`:

| Error                                                                                     | Cause                                     |
| ----------------------------------------------------------------------------------------- | ----------------------------------------- |
| `--project has no folder.`                                                                 | `--project` is the last argument          |
| `The project folder <PROJECT> does not exist.`                                             | The folder of `--project` is missing      |
| `<PROJECT> has no cloudeko.yaml. Give the project with --project, or run cloudeko in its folder.` | The project folder has no `cloudeko.yaml` |
| `<BUNDLE> is a bundle, which runs its own cloudeko.yaml, so --project is not allowed.`     | `--project` is given in a bundle          |

## Options of bin/cloudeko

| Option                         | What it is                                                         |
| ------------------------------ | ------------------------------------------------------------------ |
| `--project <PROJECT>`          | The folder of `cloudeko.yaml`. Required                            |
| `--data <DATA>`                | The folder of the state, the secrets, and the files that the application writes. Required |
| `--runtime <RUNTIME>`          | The folder for the sockets and the other runtime files, at a path short enough for a Unix domain socket. Required |
| `--supervisor-socket <SOCKET>` | The socket of `cloudeko-supervisor`. Required                      |
| `--artifacts-socket <SOCKET>`  | The socket of `cloudeko-artifacts`. Required                       |
| `--kms-socket <SOCKET>`        | The socket of `cloudeko-kms`. Required                             |
| `--distribution <FOLDER>`      | The folder of the launchers and binaries that `cloudeko build` copies into a bundle |

## Commands

| Command        | What it does                                                                         |
| -------------- | ------------------------------------------------------------------------------------ |
| `validate`     | Checks `cloudeko.yaml` and the values of each environment, for every target          |
| `environments` | Prints each environment with its mode and its target on this machine                 |
| `plan`         | Prints what `apply` would change                                                     |
| `apply`        | Plans an environment, prints the plan, and applies it                                |
| `destroy`      | Plans to delete every resource in an environment, prints the plan, then applies it   |
| `dev`          | Applies a live environment, then applies each change to its files until it stops     |
| `lock`         | Writes the SHA-256 digest of each URL to `cloudeko.lock`                             |
| `build`        | Writes a bundle of the application for this machine                                  |
| `status`       | Prints each workload with its state, process and restarts                            |
| `logs`         | Prints the lines that a workload wrote                                               |
| `start`        | Starts a workload, or every workload, with the keys of the last apply                |
| `stop`         | Stops a workload, or every workload, and keeps the state                             |
| `restart`      | Stops a workload, then starts it with the keys of the last apply                     |
| `secret`       | Sets, deletes and lists the values of secrets                                        |
| `update`       | Lists, plans, installs and rolls back versions from the update feed                  |
| `serve`        | Serves the orchestrator service of every environment on a socket                     |

### validate

```sh
cloudeko validate
```

```txt
cloudeko.yaml is valid for every target and environment.
```

### environments

```sh
cloudeko environments
```

```txt
ENVIRONMENT  MODE       TARGET
dev          live       {os=linux, arch=x64, env=dev}
staging      immutable  {os=linux, arch=x64, env=staging}
production   immutable  {os=linux, arch=x64, env=production}
```

### plan

```sh
cloudeko plan --env <ENVIRONMENT>
```

Prints each change with its action, its address and the keys that cause it, then a summary. A key whose value is not
known until an earlier change is applied shows as `(known after apply)`:

```txt
Planning dev...
  ~ builds.weather-jar
  -/+ workloads.migrate-weather (command)
      command: ["<PROJECT>/.cloudeko/artifacts/sha256/760f91b22c3efc9bd1b64ff950598231be82928cc807e30691a0e7a2995a62c0/files/jdk-25.0.5.1+2/bin/java","-jar","<PROJECT>/weather/target/weather.jar","migrate"] -> (known after apply)
  -/+ workloads.weather (command)
      command: ["<PROJECT>/.cloudeko/artifacts/sha256/760f91b22c3efc9bd1b64ff950598231be82928cc807e30691a0e7a2995a62c0/files/jdk-25.0.5.1+2/bin/java","-Xmx256m","-jar","<PROJECT>/weather/target/weather.jar"] -> (known after apply)
  r workloads.frontend (depends on workloads.weather)
  r workloads.proxy (depends on workloads.frontend)
Plan for dev: 1 to update, 2 to replace, 2 to restart
```

| Mark  | Action  | What the apply does                                             |
| ----- | ------- | --------------------------------------------------------------- |
| `+`   | create  | Creates the resource                                            |
| `~`   | update  | Changes the resource in place                                   |
| `-/+` | replace | Deletes the resource, then creates it again                     |
| `r`   | restart | Starts a workload again with the same keys, because a workload it reads is replaced |
| `-`   | delete  | Deletes the resource                                            |

With no change, it prints `No changes.`.

### apply

```sh
cloudeko apply --env <ENVIRONMENT> [--bundle <BUNDLE>]
```

| Option                  | What it is                                                                     |
| ----------------------- | ------------------------------------------------------------------------------ |
| `--env <ENVIRONMENT>`   | The environment to plan and apply. Required                                    |
| `--bundle <BUNDLE>`     | In a bundle only: the folder of a new bundle, which replaces the files of this one before the plan. When its binaries differ, the launcher restarts the services with them first. For more information, refer to [Bundle](bundle.md#replace-a-bundle) |

Prints the plan, then each change as it ends, and every 10 s the changes that still run:

```txt
Applying 3 changes...
  ok      workloads.weather    replaced   0.4s
  ok      workloads.frontend   restarted  0.1s
  ok      workloads.proxy      restarted  0.2s
Applied 3 changes in 0.8s. The state is at serial 18.
```

A failed change prints `failed` with its error, and the command exits with `1`. The changes that ended before it stay
applied.

### destroy

```sh
cloudeko destroy --env <ENVIRONMENT>
```

Deletes every resource of the environment, each after the resources that depend on it, then the folder of the
environment, `<DATA>/environments/<ENVIRONMENT>/`, with its state and the value of each of its secrets. The other
environments of the data folder keep theirs.

### dev

```sh
cloudeko dev [--env <ENVIRONMENT>]
```

| Option                | What it is                                  |
| --------------------- | ------------------------------------------- |
| `--env <ENVIRONMENT>` | A live environment. Default: `dev`          |

Removes the workload processes that an earlier run left, applies the environment, and prints the log lines of each
workload as `<NAME> | <LINE>`. It applies each change to `cloudeko.yaml`, the values files, the inputs of the builds,
and the path artifacts. When you press Ctrl+C, or the standard input ends, it stops and removes every workload process,
and keeps the state. Then the launcher stops the supervisor and prints:

```txt
Stopped every workload and the supervisor of <PROJECT>/.cloudeko.
```

For more information, refer to [Run a project with cloudeko dev](../how-to/run-a-project-with-cloudeko-dev.md).

### lock

```sh
cloudeko lock
```

Downloads each URL of the artifacts, for every target and environment, once, and writes its digest to
`cloudeko.lock`:

```txt
http://127.0.0.1:8099/hello/1.0.0/hello.tar.gz: sha256:5c71756d391d9208c77a702c6ac1f1c525c3fb774b1cb309bf8a7209ee1f46a5
Locked 1 URLs in cloudeko.lock.
```

It fails in a bundle, and for a URL that reads an attribute not known before an apply.

### build

```sh
cloudeko build --target <TARGET> --output <FOLDER> [--env <ENVIRONMENT>]
```

| Option                | What it is                                                               |
| --------------------- | ------------------------------------------------------------------------ |
| `--target <TARGET>`   | The target, such as `linux-x64`: the values of a target joined by `-`. Required |
| `--output <FOLDER>`   | The folder that gets the folder and the archive of the bundle. Required  |
| `--env <ENVIRONMENT>` | The live environment whose builds run. Default: `dev`                    |

Applies the builds and artifacts of the environment, then writes the bundle:

```txt
Built the bundle <PROJECT>/dist/weather-<VERSION>-linux-x64.
```

The target is the target of this machine. For more information, refer to [Bundle](bundle.md).

### status

```sh
cloudeko status --env <ENVIRONMENT>
```

```txt
WORKLOAD         STATE      PID      RESTARTS
state            running    4159038  0
pubsub           running    4159071  0
migrate-weather  succeeded  -        0
weather          running    4171388  0
frontend         running    4171441  0
proxy            running    4171453  0
```

### logs

```sh
cloudeko logs <WORKLOAD> --env <ENVIRONMENT> [--stdout | --stderr] [-n <LINES>] [-f]
```

| Option                | What it is                                                                   |
| --------------------- | ---------------------------------------------------------------------------- |
| `--env <ENVIRONMENT>` | The environment. Required                                                    |
| `--stdout`            | Prints only the lines of the standard output stream                          |
| `--stderr`            | Prints only the lines of the standard error stream                           |
| `-n`, `--lines <LINES>` | How many of the last lines to print. Default: `100`, or none with `--follow` |
| `-f`, `--follow`      | Prints each next line, until Ctrl+C or the end of the process                |

### start, stop and restart

```sh
cloudeko start --env <ENVIRONMENT> [<WORKLOAD>]
cloudeko stop --env <ENVIRONMENT> [<WORKLOAD>]
cloudeko restart --env <ENVIRONMENT> <WORKLOAD>
```

Without `<WORKLOAD>`, `start` and `stop` act on every workload in the state. They never plan, and never write the
state. `start` and `restart` use the keys of the last apply, and fail when a key evaluates to another value now.

```txt
Stopped every workload of dev.
Started every workload of dev.
Restarted the workload weather.
Stopped the workload frontend.
Started the workload frontend.
```

### secret

```sh
cloudeko secret set --env <ENVIRONMENT> <NAME>
cloudeko secret list --env <ENVIRONMENT>
cloudeko secret delete --env <ENVIRONMENT> <NAME>
```

`set` reads the value from the standard input, as it is, with any line break. `list` prints the secrets that have a
value, never their values. For more information, refer to
[Set, list and delete secrets](../how-to/set-list-and-delete-secrets.md).

### update

```sh
cloudeko update list --env <ENVIRONMENT>
cloudeko update plan --env <ENVIRONMENT> <PACKAGE> <VERSION>
cloudeko update install --env <ENVIRONMENT> <PACKAGE> <VERSION>
cloudeko update rollback --env <ENVIRONMENT> <PACKAGE>
```

`list` prints each version of the feed that is newer than the installed one. `plan` prints the plan of an install.
`install` plans and applies it. `rollback` installs the version that was installed before the current one.

```txt
PACKAGE  UPDATE          NOTES
hello    1.0.0 -> 1.1.0  A new greeting
```

### serve

```sh
cloudeko serve [--foreground]
```

Starts the process `cloudeko-serve` under the supervisor, and returns once it serves the
[Orchestrator service](orchestrator-service.md) of every environment of the data folder on `<RUNTIME>/cloudeko.sock`,
in the runtime folder of the data folder.
Each call names its environment. A second `serve` replaces the first. With `--foreground`, it serves in this process
until it is stopped.

```txt
The orchestrator of every environment serves on <RUNTIME>/cloudeko.sock.
```

## Exit codes

| Code | When                                                                                   |
| ---- | -------------------------------------------------------------------------------------- |
| `0`  | The command succeeded                                                                  |
| `1`  | The command failed. It prints the error to the standard error stream                   |
| `2`  | A required option or argument is missing or unknown, or `secret` or `update` has no command. It prints the error and the help |

A plan or an apply that fails prints `failed:` and the error:

```txt
failed: secrets.greeting has no value. Set one with cloudeko secret set greeting.
```
