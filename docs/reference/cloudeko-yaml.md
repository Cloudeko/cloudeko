# cloudeko.yaml

`cloudeko.yaml` declares an application: its targets, its environments, and its resources. It is in the project
folder, next to the values file of each environment and `cloudeko.lock`.

```yaml
name: weather
version: 0.1.0 # x-release-please-released-version

labels:
  os:   [linux, windows]
  arch: [x64, arm64]

targets:
  - {os: linux,   arch: x64}
  - {os: windows, arch: x64}

environments:
  dev:        {mode: live,      values: dev.vars.yaml}
  production: {mode: immutable, values: production.vars.yaml}

variables:
  memory: {type: string, default: 128m}

secrets:
  favourites-password:
    when: {env: production}
    description: The password of the favourites database

artifacts:
  java:
    strip: 1
    url:
      select:
        - when: {os: linux}
          value: https://example.com/jdk-25-linux-x64.tar.gz
        - when: {os: windows}
          value: https://example.com/jdk-25-windows-x64.zip

builds:
  weather-jar:
    dir: weather
    command: [mvn, -q, package]
    outputs: [target/weather.jar]

workloads:
  weather:
    run: always
    command: ["${artifacts.java.dir}/bin/java", "-Xmx${var.memory}", -jar, "${builds.weather-jar.dir}/target/weather.jar"]
    env:
      PORT: "8081"
    ready: {http: "http://127.0.0.1:8081/ready"}
```

## Top-level keys

| Key            | Type                      | Required | What it is                                                       |
| -------------- | ------------------------- | -------- | ---------------------------------------------------------------- |
| `name`         | Text                      | Yes      | The name of the application, which a bundle and its state carry |
| `version`      | Text                      | Yes      | The version of the application, which a bundle carries           |
| `labels`       | Map of name to list of text | Yes    | The labels of a target, and the values each label takes          |
| `targets`      | List of maps              | Yes      | The machines that the application runs on                        |
| `environments` | Map of name to environment | Yes     | The environments of the application                              |
| `variables`    | Map of name to variable   | No       | The variables that the values files set                          |
| `secrets`      | Map of name to secret     | No       | The secrets, whose values `cloudeko-kms` encrypts                |
| `artifacts`    | Map of name to artifact   | No       | The files to download, or to take from the project folder        |
| `builds`       | Map of name to build      | No       | The commands that make files in the project folder               |
| `workloads`    | Map of name to workload   | No       | The programs to run                                              |
| `updates`      | Map                       | No       | The signed feed that new versions of packages come from          |

Any other key fails. A key that appears twice in a map fails.

Each name of a label, environment, variable, resource and package starts with a letter, and has only letters, digits,
`-` and `_`.

## Labels and targets

`labels` declares each label with the values it takes, such as `os: [linux, windows]`. A label has at least one value,
and no value twice. A label cannot be named `env`: `env` is the label whose values are the names of the environments.

`targets` lists at least one target. A target sets a value for every label, and does not set `env`. No target is
listed twice.

A target is named by its values joined by `-`, in the order of `labels`, such as `linux-x64`. The target of an
environment is the target of the machine, with `env` set to the name of the environment, such as
`{os=linux, arch=x64, env=dev}`. `cloudeko` reads `os` and `arch` of the machine as `linux` or `windows`, and `x64` or
`arm64`. When `targets` does not list the target of the machine, a plan fails.

## Environments

Each environment has two keys:

| Key      | Type | Required | What it is                                                                     |
| -------- | ---- | -------- | ------------------------------------------------------------------------------ |
| `mode`   | Text | Yes      | `live` or `immutable`                                                          |
| `values` | Text | Yes      | The path of the values file of the environment, relative to the project folder |

`environments` declares at least one environment. A `live` environment runs from the project folder and runs its
builds. An `immutable` environment runs only from a bundle. For more information, refer to
[Live and immutable environments](../concepts/live-and-immutable-environments.md).

## Variables

Each variable has up to three keys:

| Key           | Type | Required | What it is                                                              |
| ------------- | ---- | -------- | ----------------------------------------------------------------------- |
| `type`        | Text | Yes      | `string`, the only type                                                 |
| `default`     | Text | No       | The value when the values file of an environment does not set one       |
| `description` | Text | No       | What the variable is for                                                |

A variable without a default fails each environment whose values file does not set it.

## Values files

A values file is a YAML map from the name of a variable to its value, for one environment:

```yaml
units: metric
memory: 512m
favourites-password: ${secrets.favourites-password.value}
```

A value is text. It can be a `select`, and it can contain references, such as the value of a secret. A name that
`variables` does not declare fails. An empty file fails: write `{}` for an environment that sets no variable.

## Resources

`secrets`, `artifacts`, `builds` and `workloads` are the sections. Each entry of a section is a resource, with the
address `<SECTION>.<NAME>`, such as `workloads.weather`. Each resource can have the key `when`, and the keys of its
section. Any other key fails.

### when

`when` limits a resource to the targets that it matches. It maps labels to a value or a list of values:

```yaml
when: {os: [linux, windows], env: [staging, production]}
```

A target matches when it has one of the listed values for every label that `when` names. A label that `labels` does
not declare, or a value that the label does not take, fails. A resource that a target does not match does not exist
for that target, and a reference to it fails.

### secrets

| Key           | Type | Required | What it is                |
| ------------- | ---- | -------- | ------------------------- |
| `description` | Text | No       | What the secret is for    |

A secret has the attribute `value`. A plan shows it as `(sensitive)`, and the state never stores it. A plan fails
while a secret of the environment has no value. Set a value with `cloudeko secret set`.

### artifacts

| Key     | Type    | Required        | Default | What it is                                                         |
| ------- | ------- | --------------- | ------- | ------------------------------------------------------------------ |
| `url`   | Text    | One of the two  |         | An `http://` or `https://` URL to download                         |
| `path`  | Text    | One of the two  |         | A file or folder, relative to the project folder                   |
| `strip` | Integer | No              | `0`     | How many leading folders to remove from the files, 0 or more       |

An artifact has exactly one of `url` and `path`. `cloudeko-artifacts` unpacks a file whose name ends with `.tar.gz`,
`.tgz`, `.tar.xz`, `.txz` or `.zip`, and keeps any other file as it is. With `strip: 1`, an archive that has one
folder at its top gives the files of that folder. When the files do not all share that many leading folders, the
apply fails.

A `url` needs its SHA-256 digest in `cloudeko.lock`, which `cloudeko lock` writes. A plan fails while the lock has no
digest for it. A `path` is copied, and must stay in the project folder for a bundle to hold it.

An artifact has these attributes:

| Attribute | What it is                                                        |
| --------- | ----------------------------------------------------------------- |
| `dir`     | The folder of the files, which `cloudeko-artifacts` keeps read-only |
| `digest`  | The SHA-256 digest of the content, such as `sha256:<HEX>`         |

### builds

| Key       | Type          | Required | Default      | What it is                                                         |
| --------- | ------------- | -------- | ------------ | ------------------------------------------------------------------ |
| `dir`     | Text          | Yes      |              | The folder the command runs in, relative to the project folder     |
| `command` | List of text  | Yes      |              | The program and its arguments                                      |
| `outputs` | List of text  | Yes      |              | The globs of the files that the command makes, relative to `dir`   |
| `inputs`  | List of text  | No       | `[$DEFAULT]` | The globs of the files that the command reads, relative to `dir`   |
| `path`    | List of text  | No       | `[]`         | Folders to look up the program in, before `PATH`                   |
| `env`     | Map of text   | No       | `{}`         | Environment variables to add to the environment of `cloudeko`      |

`outputs` is not empty. Each glob of `outputs` that does not start with `!` must match at least one file after the
command ran, or the apply fails.

An entry of `inputs` is one of these:

| Entry      | What it adds                                                                                   |
| ---------- | ---------------------------------------------------------------------------------------------- |
| `$DEFAULT` | The files that `git ls-files --cached --others --exclude-standard` lists in `dir`              |
| `<GLOB>`   | The files that match the glob, such as `src/**` or `package.json`                              |
| `!<GLOB>`  | Removes the files that match the glob from the inputs, such as `!target/**`                    |

A glob is a glob of `java.nio.file.FileSystem.getPathMatcher`, where `**` crosses folders and `*` does not. When `dir`
is not in a git repository, `$DEFAULT` fails, and the build has to list its `inputs`.

A build has these attributes:

| Attribute | What it is                                                                       |
| --------- | -------------------------------------------------------------------------------- |
| `dir`     | The entry of the run in the build cache, `<DATA>/cache/builds/<KEY>/`, with the outputs at their paths in `dir`. In a bundle, the absolute path of `dir` in the bundle |
| `key`     | The digest of the inputs and the keys of the build, which the cache looks up     |
| `digest`  | The digest of the outputs                                                        |

For more information, refer to [Builds and the build cache](../concepts/builds-and-the-build-cache.md).

### workloads

| Key        | Type         | Required               | Default                 | What it is                                     |
| ---------- | ------------ | ---------------------- | ----------------------- | ---------------------------------------------- |
| `run`      | Text         | Yes                    |                         | `always` or `once`                             |
| `command`  | List of text | Yes                    |                         | The program and its arguments, not empty       |
| `ready`    | Map          | With `run: always` only |                        | How to check that the program is ready         |
| `stop`     | Text         | No                     | `10s`                   | How long the program has to stop before it is killed |
| `dir`      | Text         | No                     | The data folder of the workload | The working folder, relative to the project folder |
| `path`     | List of text | No                     | `[]`                    | Folders to look up the program in, before `PATH` |
| `env`      | Map of text  | No                     | `{}`                    | Environment variables of the program           |
| `wait_for` | List of text | No                     | `[]`                    | Workloads to start before this one             |

A workload with `run: always` runs until it is stopped. `cloudeko-supervisor` starts it again when it exits. It
requires `ready`. A workload with `run: once` runs to its end. It has started when it exits with `0`, and it cannot
have `ready`.

`ready` has exactly one check, and an optional `timeout`:

| Key       | Value                                       | Passes when                                       |
| --------- | ------------------------------------------- | ------------------------------------------------- |
| `http`    | An `http://` or `https://` URL              | A `GET` request returns a `2xx` status            |
| `tcp`     | `<HOST>:<PORT>`, such as `127.0.0.1:8081`   | A connection opens                                |
| `socket`  | A path, relative to the working folder, such as `${self.runtime}/state.sock` | A connection to the Unix domain socket opens |
| `timeout` | A duration                                  | Default `60s`. The check fails after it           |

`cloudeko` runs the check every 100 ms. When the timeout passes, or the program exits before it is ready, `cloudeko`
stops the program and the apply fails.

A duration is a number with `ms`, `s` or `m`, such as `500ms`, `10s` or `2m`.

The program of `command` is looked up in the `path` folders, then in the `PATH` of `cloudeko`, unless it is a path.
On Windows, a name without an extension is also looked up with `.exe`, `.cmd` and `.bat`. The program gets the
variables of `env`, and these:

| Variable               | Value                                                                |
| ---------------------- | -------------------------------------------------------------------- |
| `DATA_DIR`             | The data folder of the workload, `<DATA>/environments/<ENVIRONMENT>/workloads/<NAME>` |
| `CLOUDEKO_ENVIRONMENT` | The name of the environment                                          |
| `PATH`                 | The `path` folders, then the `PATH` of `cloudeko`                    |

Each entry of `wait_for` is the address of another workload, such as `workloads.migrate-weather`. A workload also
starts after each workload that it references.

A workload has these attributes:

| Attribute | What it is                                                            |
| --------- | --------------------------------------------------------------------- |
| `data`    | The data folder of the workload, which stays when the workload stops  |
| `runtime` | The runtime folder of the workload, `<RUNTIME>/<ENVIRONMENT>/<NAME>`, for its sockets and other runtime files |
| `pid`     | The process ID, for `run: always`                                     |
| `exit`    | The exit code, `0`, for `run: once`                                  |
| `stop`    | The `stop` duration                                                   |

The workload's runtime folder is in the runtime folder of the data folder, whose path is short enough for a Unix domain socket,
however deep the project is. For where it is, refer to [Command](command.md#the-launcher). `cloudeko` creates the runtime
folder before the workload starts, and removes it when the workload stops, is deleted, or its environment is
destroyed. Keep data in `data`, and put only sockets and other files that a new process does not need in `runtime`:

```yaml
workloads:
  state:
    run: always
    command: ["${artifacts.cloudeko-state.dir}/cloudeko-state", "${self.data}", "${self.runtime}/state.sock"]
    ready: {socket: "${self.runtime}/state.sock"}
  weather:
    run: always
    command: [java, -jar, weather.jar]
    env:
      STATE_SOCKET: ${workloads.state.runtime}/state.sock
    ready: {http: "http://127.0.0.1:8081/ready"}
```


## updates

| Key        | Type                    | Required | What it is                                                         |
| ---------- | ----------------------- | -------- | ------------------------------------------------------------------ |
| `feed`     | Text                    | Yes      | The URL of the update feed                                         |
| `key`      | Text                    | Yes      | `ed25519:` and the public key, in base64, that signs the feed      |
| `packages` | Map of name to package  | Yes      | The packages that the feed updates, at least one                   |

Each package has two keys:

| Key        | Type | Required | What it is                                                          |
| ---------- | ---- | -------- | ------------------------------------------------------------------- |
| `artifact` | Text | Yes      | The address of the artifact that downloads the package, such as `artifacts.hello` |
| `version`  | Text | Yes      | The variable whose value is the version, such as `var.hello-version` |

To install a version, `cloudeko` sets the variable to the version, and the artifact downloads the file with the
digest that the feed lists. For more information, refer to [Update feed](update-feed.md).

## Values

A key whose type is text can be a literal, a text with references, or a `select`. A list of text can be a list, or a
`select` whose values are lists.

### References

A reference `${...}` is replaced by a value:

| Reference                          | Value                                                         |
| ---------------------------------- | ------------------------------------------------------------- |
| `${var.<NAME>}`                    | The value of a variable in the environment                    |
| `${target.<LABEL>}`                | The value of a label of the target, such as `${target.os}`    |
| `${self.<ATTRIBUTE>}`              | An attribute of the resource itself, such as `${self.data}`   |
| `${<SECTION>.<NAME>.<ATTRIBUTE>}`  | An attribute of another resource, such as `${artifacts.java.dir}` |

A text can mix literals and references, such as `"-Xmx${var.memory}"`. A `${...}` has one reference, and no operator
or function. `self` works only in the keys of a resource. When a key is exactly one reference, the reference keeps its
type, so `dir: ${workloads.weather.pid}` fails because `pid` is an integer.

A resource that references another resource is applied after it. A plan shows a key that reads an attribute not
known yet as `(known after apply)`.

### select

A `select` gives a value for each target:

```yaml
command:
  select:
    - when: {os: windows}
      value: ["${artifacts.node.dir}/node.exe", server.js]
    - default: ["${artifacts.node.dir}/bin/node", server.js]
```

Each entry is `when` with `value`, or `default`. A target takes the value of the most specific entry that matches
it. An entry is more specific than another when its `when` names every label of the other, and at least one more.
A `select` fails for a target when no entry matches and it has no `default`, and when two entries match and neither is
more specific. A `select` has at most one `default`.

## Errors

`cloudeko` checks the project when it reads it. `cloudeko validate` checks every target and environment. A plan checks
the target of the machine. An error names the file, the line, the column, and what is wrong:

```txt
<PROJECT>/cloudeko.yaml:24:5: workloads.hello has no run.
```

```txt
<PROJECT>/cloudeko.yaml:25:10: ${artifacts.web.dir}: artifacts.web does not exist.
```

```txt
<PROJECT>/cloudeko.yaml:25:7: workloads.hello.command has two entries for the target {os=linux, arch=x64, env=dev}, at lines 26 and 28, and neither is more specific.
```

The command prints the error to the standard error stream and exits with `1`.
