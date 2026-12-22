# Lock, build and ship a bundle

A bundle runs the application on a server with no network and no build tools. You build it on a machine of the same
target, copy it to the server, and apply an immutable environment there. This page ships the weather example of this
repository to a Linux server on x64.

## Lock the downloads

In the project folder, write the digest of each URL to `cloudeko.lock`:

```sh
cloudeko lock
```

It prints each URL with its digest. For a project with one URL, it prints:

```txt
http://127.0.0.1:8099/hello/1.0.0/hello.tar.gz: sha256:5c71756d391d9208c77a702c6ac1f1c525c3fb774b1cb309bf8a7209ee1f46a5
Locked 1 URLs in cloudeko.lock.
```

Commit `cloudeko.lock`. Run `cloudeko lock` again each time you change a URL.

## Build the bundle

On a Linux machine on x64, build the bundle for the target `linux-x64`:

```sh
cloudeko build --target linux-x64 --output dist
```

The command applies the builds and artifacts of `dev` first, so the bundle has their current files:

```txt
Planning dev...
No changes.
Applied 0 changes in 0.0s. The state is at serial 29.
Built the bundle <PROJECT>/dist/weather-<VERSION>-linux-x64.
```

`dist/` now has the folder `weather-<VERSION>-linux-x64/` and the archive `weather-<VERSION>-linux-x64.tar.gz`,
where `<VERSION>` is the `version` in `cloudeko.yaml`. For the content of the bundle, refer to
[Bundle](../reference/bundle.md).

## Run it on the server

1. Copy the archive to the server, and unpack it:

   ```sh
   scp dist/weather-<VERSION>-linux-x64.tar.gz server.example.com:
   ssh server.example.com
   tar -xzf weather-<VERSION>-linux-x64.tar.gz
   cd weather-<VERSION>-linux-x64
   ```

   The bundle can be in a folder of any depth. Its data stays in `data/`, and the sockets of the services and of the
   workloads are in the runtime folder of `data/`, `$XDG_RUNTIME_DIR/cloudeko/<ID>/`, whose path is short enough for
   a Unix domain socket. For where it is, refer to [Command](../reference/command.md#the-launcher).

2. Set the secrets that the environment reads. In the weather example, only `production` reads a secret:

   ```sh
   printf '%s' "$FAVOURITES_PASSWORD" | ./cloudeko secret set --env production favourites-password
   ```

3. Apply the environment, such as `staging`:

   ```sh
   ./cloudeko apply --env staging
   ```

   The launcher starts the services with their data in `data/`. The command prints the plan and each change, and
   ends with the serial of the state, such as:

   ```txt
   Applied 15 changes in 3.8s. The state is at serial 15.
   ```

The workloads keep running after the command. `./cloudeko status --env staging` prints them, and
`./cloudeko shutdown` stops them with the services. The same bundle can also run `production`, with its own state in
`data/environments/production/`. The weather example opens the same ports in each environment, so stop one with
`./cloudeko stop --env staging` before you apply the other.

## Change a value

Edit the values file of the environment in the bundle, such as `memory: 192m` in `staging.vars.yaml`, and apply again.
Only the workloads that read the value change:

```txt
Planning staging...
  -/+ workloads.weather (command)
      command: ["<BUNDLE>/data/artifacts/sha256/2ec73f02c2ab81ffc0589e7b9e30bd4ea7041815904cca7ce1f0c8518b851e3d/files/jdk-25.0.5.1+2/bin/java","-Xmx128m","-jar","<BUNDLE>/weather/target/weather.jar"] -> ["<BUNDLE>/data/artifacts/sha256/2ec73f02c2ab81ffc0589e7b9e30bd4ea7041815904cca7ce1f0c8518b851e3d/files/jdk-25.0.5.1+2/bin/java","-Xmx192m","-jar","<BUNDLE>/weather/target/weather.jar"]
  r workloads.frontend (depends on workloads.weather)
  r workloads.proxy (depends on workloads.frontend)
Plan for staging: 1 to replace, 2 to restart
Applying 3 changes...
  ok      workloads.weather    replaced   0.5s
  ok      workloads.frontend   restarted  0.1s
  ok      workloads.proxy      restarted  0.2s
Applied 3 changes in 0.9s. The state is at serial 18.
```

`<BUNDLE>` is the folder of the bundle on the server.

## Ship a new version

1. Raise `version` in `cloudeko.yaml`, such as to `1.1.0`, and build the bundle again.
2. Copy the new archive to the server, and unpack it next to the running bundle.
3. In the running bundle, apply the new one:

   ```sh
   ./cloudeko apply --env staging --bundle ../weather-1.1.0-linux-x64
   ```

   The command replaces the files of the running bundle with those of the new one, and keeps `data/`. The plan
   changes only what differs:

   ```txt
   Planning staging...
     ~ builds.weather-jar
     -/+ workloads.migrate-weather (builds.weather-jar)
         builds.weather-jar: sha256:395bd27e772d864286f76d34363cd18c7060774d265c7510875348994af4eea6 -> sha256:b864fa6f7209df2405a17aa5f4e870f068387f23580006026ce3d06e6aa5ca64
     -/+ workloads.weather (builds.weather-jar)
         builds.weather-jar: sha256:395bd27e772d864286f76d34363cd18c7060774d265c7510875348994af4eea6 -> sha256:b864fa6f7209df2405a17aa5f4e870f068387f23580006026ce3d06e6aa5ca64
     r workloads.frontend (depends on workloads.weather)
     r workloads.proxy (depends on workloads.frontend)
   Plan for staging: 1 to update, 2 to replace, 2 to restart
   Applying 5 changes...
     ok      builds.weather-jar          updated    0.0s
     ok      workloads.migrate-weather   replaced   0.1s
     ok      workloads.weather           replaced   0.4s
     ok      workloads.frontend          restarted  0.1s
     ok      workloads.proxy             restarted  0.1s
   Applied 5 changes in 0.8s. The state is at serial 19.
   ```

   The new bundle brings its own values files, so a value that you edited in the running bundle is back to the
   value of the new one. The folder keeps its name, and `bundle.json` holds the version that it runs:

   ```sh
   grep '"version"' bundle.json
   ```

   ```txt
     "version" : "1.1.0",
   ```

   When the new bundle has other binaries in `bin/`, the command stages them, and the launcher restarts the services
   with them before the apply. For more information, refer to [Bundle](../reference/bundle.md#replace-a-bundle).
