# Builds and the build cache

A build runs a command in a folder of the project, such as `mvn -q package` in `weather/`, and makes files there,
such as `weather/target/weather.jar`. `cloudeko` keeps a copy of these outputs in the build cache, and a workload
reads them through the attribute `dir` of the build, which is the folder of that copy:

```yaml
builds:
  weather-jar:
    dir: weather
    command: [mvn, -q, package]
    outputs: [target/weather.jar]

workloads:
  weather:
    run: always
    command: ["${artifacts.java.dir}/bin/java", -jar, "${builds.weather-jar.dir}/target/weather.jar"]
    ready: {http: "http://127.0.0.1:8081/ready"}
```

## When a build runs

A plan computes the key of each build: a SHA-256 digest of the keys of the build and of the content of its inputs.
When the key is the one of the last apply, the build has no change. When it differs, the plan updates the build, and
the resources that read the build change after it:

```txt
Planning dev...
  ~ builds.weather-jar
  -/+ workloads.migrate-weather (builds.weather-jar)
      builds.weather-jar: sha256:97bcfbf8629137e4359ac6eea64d0a02f5fec0b13cdedb0a1236fc9ca7c849c7 -> (known after apply)
  -/+ workloads.weather (builds.weather-jar)
      builds.weather-jar: sha256:97bcfbf8629137e4359ac6eea64d0a02f5fec0b13cdedb0a1236fc9ca7c849c7 -> (known after apply)
  r workloads.frontend (depends on workloads.weather)
  r workloads.proxy (depends on workloads.frontend)
Plan for dev: 1 to update, 2 to replace, 2 to restart
Applying 5 changes...
  ok      builds.weather-jar          updated    4.6s
  ok      workloads.migrate-weather   replaced   0.0s
  ok      workloads.weather           replaced   0.5s
  ok      workloads.frontend          restarted  0.1s
  ok      workloads.proxy             restarted  0.8s
Applied 5 changes in 6.1s. The state is at serial 38.
```

The plan names the build as the reason, with the digest of its outputs before and after. The new digest is known only
once the build runs.

The inputs are `[$DEFAULT]` unless the build lists them: the files that git lists in `dir`, which leaves out the files
that `.gitignore` ignores. A build lists its inputs to read fewer files, or when `dir` is not in a git repository. The
weather example installs the packages of its frontend in one build, and generates and bundles its code in another:

```yaml
builds:
  frontend-packages:
    dir: frontend
    path: ["${artifacts.node.dir}/bin"]
    command: [npm, ci]
    inputs: [package.json, package-lock.json]
    outputs: [node_modules/**]
  frontend:
    dir: .
    path: ["${builds.frontend-packages.dir}/node_modules/.bin", "${artifacts.node.dir}/bin"]
    env:
      NODE_PATH: ${builds.frontend-packages.dir}/node_modules
    command: [npm, --prefix, frontend, run, build]
    inputs:
      - frontend/package.json
      - frontend/buf.gen.yaml
      - frontend/server.js
      - frontend/src/**
      - frontend/public/**
      - weather/src/main/proto/**
    outputs: [frontend/dist/**]
```

`frontend` reads the packages from the entry of `frontend-packages` in the cache, through `path` and `NODE_PATH`, so
it runs after `frontend-packages`, and again when the packages change. Its `dir` is the project folder, so that its
inputs can hold the proto file of the weather service, which it generates the client code from.

A workload reads only the outputs of a build, so list every file that it needs among the outputs. The workload
`frontend` runs `server.js` in `${builds.frontend.dir}/frontend/dist`, where the bundle has the server and the page.

The outputs are not inputs when they match an `!` glob, or when git ignores them. Keep it so: a build whose outputs
are among its inputs changes its own key each time it runs.

## How a build runs

The command runs in `dir`, with the environment of `cloudeko`, the variables of `env`, and `PATH` with the `path`
folders first. Its standard output and standard error go to `<DATA>/environments/<ENVIRONMENT>/builds/<NAME>.log`.

The build fails when the command exits with a code other than `0`, and when a glob of `outputs` matches no file. The
error names the log file.

## The cache

After a build runs, `cloudeko` copies its outputs to a new entry of the cache, `<DATA>/cache/builds/<KEY>/`, at their
paths in `dir`, and writes the run with the digest of the outputs to `<KEY>.json` beside it. `${builds.<NAME>.dir}`
is the entry of the run that the last apply made:

```txt
<PROJECT>/.cloudeko/cache/builds/1aa0bec6db4e673c8799e58867fce26773910bf42c9553e61bc616d3ac0e7797/target/weather.jar
```

A new run writes a new entry, so a running workload keeps the files that it started with while the next build runs.
When a run makes outputs with the same digest as the run before, the build keeps the entry of the run before, and
nothing that reads it changes.

When the key of a plan is the key of a kept run, the apply uses the entry of that run, and does not run the command.
Switching back to an earlier version of the inputs, such as with `git checkout`, takes the outputs from the cache.

The environments of a data folder share the cache. It keeps the last 5 runs of each build, and never deletes an
older entry while a workload in the state of any environment still reads it. A `destroy` deletes the log of each
build of the environment, and the entries that no other environment uses.

## In a bundle

A bundle holds the outputs of each build. In a bundle, a build never runs. `cloudeko` computes the digest of the
outputs that the bundle has, and the resources that read the build use them. For more information, refer to
[Bundle](../reference/bundle.md).
