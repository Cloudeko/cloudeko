# Cloudeko

A tool that runs an application on one machine: its programs, the files they download, the builds they need, and
their secrets. You declare the application in `cloudeko.yaml`. `cloudeko` plans the changes, applies them, and keeps
a state, so the next run changes only what changed.

## Get started

Declare an application with one program, which serves the folder `site/` of the project:

```yaml
name: hello
version: 1.0.0

labels:
  os:   [linux, windows]
  arch: [x64, arm64]

targets:
  - {os: linux, arch: x64}
  - {os: windows, arch: x64}

environments:
  dev: {mode: live, values: dev.vars.yaml}

variables:
  port: {type: string, default: "8090"}

artifacts:
  site:
    path: site

workloads:
  hello:
    run: always
    command: [python3, -m, http.server, "${var.port}", --bind, 127.0.0.1]
    dir: ${artifacts.site.dir}
    ready: {http: "http://127.0.0.1:${var.port}/"}
```

Write `{}` to `dev.vars.yaml`, then run the project in its folder:

```sh
cloudeko validate
cloudeko dev
```

`cloudeko dev` applies the environment `dev`, prints the log lines of each program, and applies each change to the
project files until you press Ctrl+C. These commands also work on the project:

| Command                                           | What it does                                                  |
| ------------------------------------------------- | ------------------------------------------------------------- |
| `cloudeko plan --env dev`                         | Prints what an apply would change                             |
| `cloudeko apply --env dev`                        | Applies the changes, and leaves the programs running          |
| `cloudeko status --env dev`                       | Prints each workload with its state and process               |
| `cloudeko lock`                                   | Writes the SHA-256 digest of each download to `cloudeko.lock` |
| `cloudeko build --target linux-x64 --output dist` | Writes a bundle that runs the application with no network     |
| `cloudeko shutdown`                               | Stops the services that `cloudeko` started for the project    |

Each environment keeps its state, its secrets and the data of its workloads in its own folder,
`.cloudeko/environments/<ENVIRONMENT>/` of the project, so one project folder or one bundle runs several environments.
The sockets are in a short runtime folder of the project, `$XDG_RUNTIME_DIR/cloudeko/<ID>/` on Linux, so a project
runs in a folder of any depth. A workload puts its own sockets in `${self.runtime}`, its folder there.

`cloudeko` runs over three services, which it starts for you: `cloudeko-supervisor` runs the processes,
`cloudeko-artifacts` downloads and keeps the files, and `cloudeko-kms` encrypts the secrets.

Each release has the launcher, `cloudeko`, and the three services for Linux on x64 and arm64 and Windows on x64, in an
archive: `cloudeko-linux-x64.tar.gz`, `cloudeko-linux-arm64.tar.gz` and `cloudeko-windows-x64.zip`.

## Modules

| Module                  | What it has                                                                         |
| ----------------------- | ----------------------------------------------------------------------------------- |
| `cloudeko-yaml`         | The reader of `cloudeko.yaml` and the values files                                  |
| `cloudeko-model`        | The project that the reader returns: its resources, values and references           |
| `cloudeko-plan`         | A plan, its changes, and the result of an apply                                     |
| `cloudeko-orchestrator` | The Java API that plans and applies an application                                  |
| `cloudeko-runtime`      | The provider of each section: artifacts, builds, secrets and workloads              |
| `cloudeko-update`       | The reader of a signed update feed                                                  |
| `cloudeko-publishing`   | The writer of a bundle, and its plugins                                             |
| `cloudeko-server`       | The protocol in [proto/](cloudeko-server/proto/), and the service of `cloudeko serve` |
| `cloudeko-common`       | The code that the other modules share                                               |
| `cloudeko-cli`          | The commands                                                                        |
| `cloudeko-dist`         | The native binary, the launchers and the release archives                           |
| `cloudeko-it`           | The tests that run the orchestrator with its providers and the three services       |

## Documentation

- Concept: [Plan, apply and state](docs/concepts/plan-apply-and-state.md)
- Concept: [Live and immutable environments](docs/concepts/live-and-immutable-environments.md)
- Concept: [Builds and the build cache](docs/concepts/builds-and-the-build-cache.md)
- Concept: [Bundles and the lock](docs/concepts/bundles-and-the-lock.md)
- Concept: [Supervisor, artifacts and kms](docs/concepts/supervisor-artifacts-and-kms.md)
- How to: [Install cloudeko](docs/how-to/install-cloudeko.md)
- How to: [Run a project with cloudeko dev](docs/how-to/run-a-project-with-cloudeko-dev.md)
- How to: [Lock, build and ship a bundle](docs/how-to/lock-build-and-ship-a-bundle.md)
- How to: [Set, list and delete secrets](docs/how-to/set-list-and-delete-secrets.md)
- How to: [Add an update button to an application](docs/how-to/add-an-update-button-to-an-application.md)
- How to: [Build the native image](docs/how-to/build-the-native-image.md)
- Reference: [cloudeko.yaml](docs/reference/cloudeko-yaml.md)
- Reference: [Command](docs/reference/command.md)
- Reference: [Orchestrator service](docs/reference/orchestrator-service.md)
- Reference: [Java API](docs/reference/java-api.md)
- Reference: [Update feed](docs/reference/update-feed.md)
- Reference: [Bundle](docs/reference/bundle.md)

## Run the tests

Java 25 and Maven 3.9 or later:

```sh
mvn verify
```

## License

[Apache License 2.0](LICENSE)
