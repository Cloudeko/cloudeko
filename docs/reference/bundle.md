# Bundle

A bundle is a folder that runs an application on a machine with no network: the project files, every file the
application downloads or builds, the launchers, and the binaries of `cloudeko` and its three services.
`cloudeko build` writes it, and an archive of it next to it:

```sh
cloudeko build --target linux-x64 --output dist
```

| Target          | Folder                              | Archive                                    |
| --------------- | ----------------------------------- | ------------------------------------------ |
| A Linux target  | `<OUTPUT>/<NAME>-<VERSION>-<TARGET>/` | `<OUTPUT>/<NAME>-<VERSION>-<TARGET>.tar.gz` |
| A Windows target | `<OUTPUT>/<NAME>-<VERSION>-<TARGET>/` | `<OUTPUT>/<NAME>-<VERSION>-<TARGET>.zip`   |

`<NAME>` and `<VERSION>` are `name` and `version` of `cloudeko.yaml`. The archive has the folder at its top.

## The folder

The bundle of the weather example for `linux-x64` has these entries at its top:

<!-- x-release-please-start-version -->
```sh
ls weather-0.1.0-linux-x64
```
<!-- x-release-please-end -->

```txt
artifacts
bin
bundle.json
cloudeko
cloudeko.lock
cloudeko.ps1
cloudeko.yaml
data
dev.vars.yaml
frontend
production.vars.yaml
proxy
services.yaml
staging.vars.yaml
weather
```

| Path                       | What it is                                                                        |
| -------------------------- | --------------------------------------------------------------------------------- |
| `cloudeko`, `cloudeko.ps1` | The launchers. A launcher next to `cloudeko.yaml` runs the bundle                 |
| `bin/`                     | `cloudeko` and the three services, from the distribution that ran `cloudeko build` |
| `services.yaml`            | The services that `cloudeko-supervisor` starts                                    |
| `cloudeko.yaml`, `cloudeko.lock`, the values files | The project files                                        |
| `artifacts/sha256/<HEX>/`  | The files of each URL artifact, by the digest that `cloudeko.lock` has for its URL |
| The path of a path artifact | The files of the artifact, at their path in the project, such as `proxy/`        |
| The outputs of each build  | The files that each build made, at their path in the project, such as `weather/target/weather.jar` |
| `data/`                    | The data folder: a folder for each environment, with its state, its secrets and the files of its workloads, and the downloads that they share. Empty in a new bundle. The sockets are in the runtime folder of `data/`, outside the bundle |
| `bundle.json`              | The manifest                                                                      |

A bundle holds the files of the target of the machine that ran `cloudeko build`.

## bundle.json

<!-- x-release-please-start-version -->
```json
{
  "application" : "weather",
  "version" : "0.1.0",
  "target" : {
    "os" : "linux",
    "arch" : "x64"
  },
  "files" : {
    "bin/cloudeko" : "sha256:f9df796484e2643b7fd5a44f67fa40c41c2ef46b7f4a925de0afd9985766c6ed",
    "cloudeko.yaml" : "sha256:985b1da91284229ed302eeead4460b641d43911638a8394c517abaeea7c1dbd6",
    "frontend/" : "sha256:1e1ec4b881b5a822950a26fc7a06cfdb4d667a22d3ccdd87e6639013b17655aa"
  }
}
```
<!-- x-release-please-end -->

The `files` of this example are three of the entries of the manifest of the weather example.

| Key           | What it is                                                                         |
| ------------- | ---------------------------------------------------------------------------------- |
| `application` | `name` of `cloudeko.yaml`                                                          |
| `version`     | `version` of `cloudeko.yaml`. After `apply --bundle`, the version that the folder runs |
| `target`      | The labels of the target, without `env`                                            |
| `files`       | The SHA-256 digest of each file and folder of the bundle. The path of a folder ends with `/` |

## How a bundle runs

In a bundle, `cloudeko` does these things:

- Runs from the folder of the bundle, with `data/` as the data folder.
- Takes each URL artifact whose digest the bundle has from `artifacts/sha256/<HEX>/`, and never downloads it.
- Downloads a URL that the bundle does not have, such as a version that an update installs, through
  `cloudeko-artifacts`, and accepts it only when its digest is the one in `cloudeko.lock` or in the update feed.
- Never runs a build, and reads the outputs that the bundle has.
- Applies only on an explicit `apply`, and never watches the files.

A bundle runs each immutable environment that you apply in it. Each has its own folder in
`data/environments/<ENVIRONMENT>/`, with its state, its secrets and the files of its workloads.

## Replace a bundle

`apply --bundle` replaces the files of a running bundle with those of a new one, then plans and applies:

```sh
./cloudeko apply --env production --bundle ../hello-1.1.0-linux-x64
```

The new bundle has the same `application` and `target`. The command keeps `data/`, and replaces every other file,
the launchers and `services.yaml` included. The plan changes only the resources whose keys changed.

When the binaries in `bin/` or `services.yaml` of the new bundle differ, the command never overwrites a running
binary. It copies the new `bin/` to `bin.next/`, stops the workloads of every environment, and ends. The launcher
then stops the supervisor and the services, moves `bin.next/` to `bin/`, starts the services with the new binaries,
and runs the apply with them:

```txt
Staged the binaries of ../hello-1.1.0-linux-x64 in bin.next, and stopped the workloads of every environment. The launcher restarts the services with them, then applies.
Stopped every workload and the supervisor of <BUNDLE>/data, to run the binaries of ../hello-1.1.0-linux-x64.
Starting the services of <BUNDLE>/data... ready in 0.1s
Planning production...
  + workloads.hello
      run: always
      command: ["/usr/bin/python3","-m","http.server","8090","--bind","127.0.0.1"]
      dir: <BUNDLE>/data/artifacts/sha256/51d7fba931f7267a934fa41f878f32984dbe7002492d1d745a337ab64d7cce0d/files/hello-1.1.0
      ready: {"http":"http://127.0.0.1:8090/"}
Plan for production: 1 to create
Applying 1 changes...
  ok      workloads.hello   created    0.1s
Applied 1 changes in 0.1s. The state is at serial 12.
```

The apply starts the workloads of its environment again. Start those of each other environment with
`./cloudeko start --env <ENVIRONMENT>`, or apply it. When a `bin.next/` is left, such as after a failed command, the
launcher moves it to `bin/` before it next starts the services.

The folder keeps its name, with the old version in it. `bundle.json` holds the version that the folder runs.

## The pipeline

`cloudeko build` writes a bundle with a pipeline of plugins, which it finds with `java.util.ServiceLoader`. The stages
run in this order, and the plugins of a stage run by their order, the lowest first:

| Stage       | Order | Plugin          | What it does                                               |
| ----------- | ----- | --------------- | ---------------------------------------------------------- |
| `RESOLVE`   | 100   | `artifacts`     | Adds the files of each artifact                            |
| `RESOLVE`   | 200   | `build-outputs` | Adds the outputs of each build                             |
| `RESOLVE`   | 300   | `project-files` | Adds `cloudeko.yaml`, the values files and `cloudeko.lock` |
| `RESOLVE`   | 400   | `services`      | Adds `bin/` with `cloudeko` and the three services         |
| `GENERATE`  | 100   | `launchers`     | Adds the launchers and `services.yaml`                     |
| `GENERATE`  | 1000  | `manifest`      | Adds `bundle.json`                                         |
| `WRITE`     | 100   | `folder`        | Writes the folder                                          |
| `WRITE`     | 200   | `archive`       | Writes the archive                                         |

The stage `TRANSFORM`, between `RESOLVE` and `GENERATE`, has no built-in plugin. Only the stage `WRITE` writes to the
disk.
