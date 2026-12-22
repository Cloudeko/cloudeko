# Run a project with cloudeko dev

`cloudeko dev` runs a live environment from the project folder, and applies each change to the project files while
you work. This page runs the weather example of this repository, in `examples/weather`.

1. Lock the downloads, when the project has URL artifacts and no up-to-date `cloudeko.lock`:

   ```sh
   cloudeko lock
   ```

2. Run the environment `dev` in the project folder:

   ```sh
   cd examples/weather
   cloudeko dev
   ```

   The first run downloads every artifact, runs every build, and starts every workload. While a change takes longer
   than 10 s, it prints the changes that still run:

   ```txt
   Applying 15 changes...
     ok      artifacts.node              created    6.0s
     ok      builds.weather-jar          created    8.1s
     ok      builds.frontend-packages    created    2.0s
     ok      artifacts.cloudeko-state    created    8.5s
     ok      workloads.state             created    0.1s
     ok      builds.frontend             created    0.6s
     still applying after 10s: artifacts.java (10s), artifacts.traefik (10s), artifacts.cloudeko-pubsub (10s), artifacts.proxy-config (10s)
     ok      artifacts.cloudeko-pubsub   created   12.3s
     ok      artifacts.proxy-config      created   12.3s
     ok      workloads.pubsub            created    0.0s
     still applying after 20s: artifacts.java (20s), artifacts.traefik (20s)
     ok      artifacts.traefik           created   28.1s
     still applying after 30s: artifacts.java (30s)
     still applying after 40s: artifacts.java (40s)
     still applying after 50s: artifacts.java (50s)
     still applying after 60s: artifacts.java (60s)
     ok      artifacts.java              created   61.1s
     ok      workloads.migrate-weather   created    0.0s
     ok      workloads.weather           created    0.4s
     ok      workloads.frontend          created    0.1s
     ok      workloads.proxy             created    0.1s
   Applied 15 changes in 61.8s. The state is at serial 15.
   Watching for changes. Ctrl+C stops every workload.
   ```

   Then it prints each line that a workload writes, after the name of the workload:

   <!-- x-release-please-released-start-version -->
   ```txt
   migrate-weather | Migrated the weather database: the example has no tables to change.
   frontend        | Frontend listens on port 8082, and serves the page from <PROJECT>/.cloudeko/cache/builds/bba4625a47a67ea42035fb36e64495bdcc5c278e5cbc81ade427f02cbb36ad41/frontend/dist/public.
   weather         | Weather 0.1.1 serves weather.v1.WeatherService on port 8081, with imperial units from https://api.open-meteo.com, store 'forecasts' on <RUNTIME>/dev/state/state.sock and broker 'weather' on <RUNTIME>/dev/pubsub/pubsub.sock.
   ```
   <!-- x-release-please-released-end -->

3. Change a value, such as `memory: 192m` in `dev.vars.yaml`. `cloudeko dev` reads the project again, and applies
   the change:

   ```txt
   The project files changed: reading them again.
   ```

   ```txt
   Planning dev...
     -/+ workloads.weather (command)
         command: ["<PROJECT>/.cloudeko/artifacts/sha256/760f91b22c3efc9bd1b64ff950598231be82928cc807e30691a0e7a2995a62c0/files/jdk-25.0.5.1+2/bin/java","-Xmx256m","-jar","<PROJECT>/.cloudeko/cache/builds/a36a015cd84dfb12a34556a3f29d3c1ab23009a35a3ccc6a01c23d1fda597206/target/weather.jar"] -> ["<PROJECT>/.cloudeko/artifacts/sha256/760f91b22c3efc9bd1b64ff950598231be82928cc807e30691a0e7a2995a62c0/files/jdk-25.0.5.1+2/bin/java","-Xmx192m","-jar","<PROJECT>/.cloudeko/cache/builds/a36a015cd84dfb12a34556a3f29d3c1ab23009a35a3ccc6a01c23d1fda597206/target/weather.jar"]
     r workloads.frontend (depends on workloads.weather)
     r workloads.proxy (depends on workloads.frontend)
   Plan for dev: 1 to replace, 2 to restart
   Applying 3 changes...
     ok      workloads.weather    replaced   0.6s
     ok      workloads.frontend   restarted  0.2s
     ok      workloads.proxy      restarted  0.3s
   Applied 3 changes in 1.0s. The state is at serial 18.
   Watching for changes. Ctrl+C stops every workload.
   ```

   It prints only the new lines of a workload that it already follows, and every line of the new process of a
   workload that the apply replaces.

4. Change a source file of a build, such as a class in `weather/src/`. The build runs again into a new entry of the
   build cache, and the workloads that read it are replaced. The old process keeps its files until it stops. A change
   to the proto file of the weather service, in `weather/src/main/proto/`, runs both `weather-jar` and `frontend`
   again. For more information, refer to [Builds and the build cache](../concepts/builds-and-the-build-cache.md).

5. In another terminal, in the same folder, check the workloads:

   ```sh
   cloudeko status --env dev
   cloudeko logs weather --env dev -n 5
   ```

6. Press Ctrl+C, or end the standard input. `cloudeko dev` stops and removes every workload process, and the launcher
   stops the services:

   ```txt
   Stopped every workload and the supervisor of <PROJECT>/.cloudeko.
   ```

The state stays in `.cloudeko/environments/dev/state.json`. The next `cloudeko dev` starts the workloads again, and
applies only what changed since.

`<PROJECT>` is the folder of the project in the output above, and `<RUNTIME>` its runtime folder, such as
`/run/user/1000/cloudeko/d3d14781`, which holds the sockets. When `cloudeko dev` ends, the runtime folder holds no
socket of a workload. For where it is, refer to [Command](../reference/command.md#the-launcher).

## Another live environment

`cloudeko dev` runs `dev`. To run another live environment of `cloudeko.yaml`, give its name:

```sh
cloudeko dev --env preview
```

A project folder keeps each environment in its own folder, `.cloudeko/environments/<ENVIRONMENT>/`, with its state,
its secrets and the data of its workloads. With `staging` declared as `{mode: live, values: staging.vars.yaml}`, an
apply of it after `cloudeko dev` ends plans it from its own empty state, and leaves the state of `dev` as it is:

```txt
Planning staging...
  + artifacts.java
  ...
Plan for staging: 14 to create
Applying 14 changes...
  ...
Applied 14 changes in 4.5s. The state is at serial 14.
```

The downloads and the build cache are shared, so the second environment downloads nothing again. The weather example
opens the same ports in each environment, so run one of them at a time.

An immutable environment runs only from a bundle. In a project folder, `plan` and `apply` of it fail at once:

```txt
failed: The environment staging is immutable, and runs only from a bundle, not from the project folder <PROJECT>. Make one with cloudeko build, then apply it.
```
