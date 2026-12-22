# Plan, apply and state

`cloudeko` changes an environment with a plan and an apply. A plan compares what `cloudeko.yaml` declares with the
state, and lists the changes. An apply makes the changes, and writes the state after each one. The next plan starts
from that state, so it lists only what changed since.

## Resources, keys and attributes

Each entry of `secrets`, `artifacts`, `builds` and `workloads` is a resource, such as `workloads.weather`. Its keys
are what you write in `cloudeko.yaml`, with each `select` and reference evaluated for the target of the environment.
Its attributes are what the apply returns, such as the folder of an artifact or the process ID of a workload. Other
resources read the attributes with references, such as `${artifacts.java.dir}`.

A resource that references another resource, or lists it in `wait_for`, depends on it. A plan orders the changes so
that a resource changes after the resources it depends on. An apply makes the changes that do not depend on each other
at the same time.

## The plan

A plan evaluates the keys of each resource, and compares them with the keys of the last apply:

| Action    | When                                                                                         |
| --------- | -------------------------------------------------------------------------------------------- |
| `create`  | The state has no such resource                                                               |
| `update`  | A key changed, and the provider can change the resource in place                             |
| `replace` | A key changed that the provider cannot change in place, such as the `command` of a workload  |
| `restart` | A workload that this workload reads is replaced, so it starts again with the same keys       |
| `delete`  | The state has a resource that the project no longer declares for this target                 |

The plan shows the keys that cause each change. `<RUNTIME>` is the runtime folder of the project, where the
workloads open their sockets:

```txt
Planning dev...
  -/+ workloads.weather (env)
      env: {"PORT":"8081","WEATHER_UNITS":"imperial","WEATHER_UPSTREAM":"https://api.open-meteo.com","STATE_SOCKET":"<RUNTIME>/dev/state/state.sock","PUBSUB_SOCKET":"<RUNTIME>/dev/pubsub/pubsub.sock","FAVOURITES_URL":"sqlite:favourites.db","FAVOURITES_PASSWORD":""} -> {"PORT":"8081","WEATHER_UNITS":"metric","WEATHER_UPSTREAM":"https://api.open-meteo.com","STATE_SOCKET":"<RUNTIME>/dev/state/state.sock","PUBSUB_SOCKET":"<RUNTIME>/dev/pubsub/pubsub.sock","FAVOURITES_URL":"sqlite:favourites.db","FAVOURITES_PASSWORD":""}
  r workloads.frontend (depends on workloads.weather)
  r workloads.proxy (depends on workloads.frontend)
Plan for dev: 1 to replace, 2 to restart
```

When a key changes only because the content of a build or an artifact that it reads changed, the plan names that
resource instead of the key, with its digest before and after. A new digest that only the build can tell is
`(known after apply)`:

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
```

A key that reads an attribute of a resource that the plan creates or changes is not known yet. The plan shows it as
`(known after apply)`. The apply plans that resource again once the attribute is known.

## The apply

An apply holds the lock of the state, `state.lock`, for its whole run. It fails when another apply holds the lock,
and when the state changed since the plan. It writes the state after each change, and each write adds 1 to the
serial of the state:

```txt
Applying 3 changes...
  ok      workloads.weather    replaced   0.4s
  ok      workloads.frontend   restarted  0.1s
  ok      workloads.proxy      restarted  0.2s
Applied 3 changes in 0.8s. The state is at serial 18.
```

When a change fails, the changes that depend on it do not start, and the apply fails with the error of that change.
The changes that ended stay in the state, so the next plan lists only what is left.

## The state

The state is `<DATA>/environments/<ENVIRONMENT>/state.json`. It holds the application, the target with its environment,
the serial, and for each resource:

| Field        | What it is                                                                     |
| ------------ | ------------------------------------------------------------------------------ |
| `keys`       | An HMAC-SHA256 digest of each key, which the next plan compares                |
| `shown`      | The value of each key that a plan shows, with each secret as `(sensitive)`     |
| `attributes` | The attributes that the apply returned, without the value of a secret         |

The digest key is in `<DATA>/environments/<ENVIRONMENT>/digest-key.json`, encrypted by `cloudeko-kms`. Because the state
stores digests, it never has the value of a secret, and a changed secret still changes the plan.

The state also keeps each package that an update installed, with the version before it. For more information, refer
to [Update feed](../reference/update-feed.md).

Each environment of a data folder has its own state. For more information, refer to
[Environments in a data folder](live-and-immutable-environments.md#environments-in-a-data-folder).
