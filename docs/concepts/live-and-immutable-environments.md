# Live and immutable environments

An environment is one way to run the application, such as `dev`, `staging` or `production`. Each environment has a
values file, which sets the variables, and a mode:

```yaml
environments:
  dev:        {mode: live,      values: dev.vars.yaml}
  staging:    {mode: immutable, values: staging.vars.yaml}
  production: {mode: immutable, values: production.vars.yaml}
```

The name of the environment is the value of the label `env` of its target, so `when: {env: production}` and a
`select` can differ by environment. A workload gets the name in `CLOUDEKO_ENVIRONMENT`.

## Live

A live environment runs from the project folder. It runs its builds, and downloads its URL artifacts.

While `cloudeko dev` runs, the environment watches its files, and checks the size and the modification time of each
file every second:

| Files                                          | What a change does                                   |
| ---------------------------------------------- | ---------------------------------------------------- |
| `cloudeko.yaml` and the values files           | `cloudeko` reads the project again, then plans and applies |
| The inputs of a build                          | The build runs again, and the resources that read it change |
| The files of a path artifact                   | The artifact is copied again, and the resources that read it change |

A plan of a change limits itself to the resources that the change affects. `cloudeko apply` of a live environment
applies once, and does not watch.

## Immutable

An immutable environment runs only from a bundle. In a bundle, `cloudeko` never runs a build, and takes each file
that the bundle has from the bundle. It downloads only a version that an update installs, which the bundle does not
have. The environment changes only when you run `apply`, with new values or with a new bundle, or when an update
installs a version.

In the project folder, `plan` and `apply` of an immutable environment fail before they plan anything:

```txt
failed: The environment staging is immutable, and runs only from a bundle, not from the project folder <PROJECT>. Make one with cloudeko build, then apply it.
```

## Environments in a data folder

A data folder holds every environment that you apply in it. Each environment has its own folder,
`<DATA>/environments/<ENVIRONMENT>/`, with its state, the data folders of its workloads, and its secrets. The
downloads and the build cache stay in `<DATA>/`, and every environment shares them. The sockets are in the runtime
folder of the data folder: those of the services, which every environment shares, and `<ENVIRONMENT>/<WORKLOAD>/`, the
`runtime` folder of each workload.

In a project folder, the data folder is `.cloudeko/`. A bundle has its own `data/`, so one bundle runs `staging` and
`production` side by side. The supervisor names each workload process `<APPLICATION>/<ENVIRONMENT>/<WORKLOAD>`, so two
environments never share a process. Two environments that open the same port still collide, so give each its own
port in its values file.

`cloudeko destroy --env <ENVIRONMENT>` deletes the resources of the environment, then its folder. The other
environments keep theirs.

For more information, refer to [Plan, apply and state](plan-apply-and-state.md) and [Bundle](../reference/bundle.md).
