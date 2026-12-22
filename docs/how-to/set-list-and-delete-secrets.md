# Set, list and delete secrets

A secret is a value that `cloudeko` keeps encrypted, such as a password. `cloudeko.yaml` declares the secret, and you
set its value on each machine that runs the application. The value never appears in `cloudeko.yaml`, the state, or a
plan.

## Declare a secret

Declare the secret, and read its value with `${secrets.<NAME>.value}`:

```yaml
secrets:
  greeting:
    description: The text that the page shows

artifacts:
  hello:
    url: https://example.com/hello/1.0.0/hello.tar.gz
    strip: 1

workloads:
  hello:
    run: always
    command: [python3, -m, http.server, "8090", --bind, 127.0.0.1]
    dir: ${artifacts.hello.dir}
    env:
      GREETING: ${secrets.greeting.value}
    ready: {http: "http://127.0.0.1:8090/"}
```

A values file can read a secret too, such as `favourites-password: ${secrets.favourites-password.value}`. Limit a
secret to some environments with `when`, such as `when: {env: production}`.

Until the secret has a value, a plan fails:

```txt
failed: secrets.greeting has no value. Set one with cloudeko secret set greeting.
```

## Set a value

`cloudeko secret set` reads the value from the standard input, byte for byte. Use `printf`, not `echo`, so the value
has no line break at its end:

```sh
printf '%s' "$GREETING" | cloudeko secret set --env dev greeting
```

```txt
Set the secret greeting.
```

A plan shows the value as `(sensitive)`:

```txt
  + workloads.hello
      run: always
      command: ["python3","-m","http.server","8090","--bind","127.0.0.1"]
      dir: (known after apply)
      env: {"GREETING":"(sensitive)"}
      ready: {"http":"http://127.0.0.1:8090/"}
```

Setting a new value changes the plan of each resource that reads it, so the next apply replaces those workloads.

## List the secrets

```sh
cloudeko secret list --env dev
```

The command prints the names of the secrets that have a value, never the values:

```txt
SECRET
greeting
```

## Delete a value

```sh
cloudeko secret delete --env dev greeting
```

```txt
Deleted the secret greeting.
```

The secret stays declared. The next plan fails until you set a value again.

## Errors

A command fails with `The project has no secret <NAME>.` when `cloudeko.yaml` declares no such secret. `secret set`
also fails when the standard input is empty. Each command exits with `1` after an error.

## Where the values are

Each environment keeps its own values, in `<DATA>/environments/<ENVIRONMENT>/secrets.json`, each encrypted with a
key that only `cloudeko-kms` can decrypt. `secret set`, `secret list` and `secret delete` see only the values of the
environment that `--env` names. With a value set in `production` and in `dev`, then deleted in `dev`:

```txt
$ cloudeko secret delete --env dev favourites-password
Deleted the secret favourites-password.
$ cloudeko secret list --env dev
SECRET
$ cloudeko secret list --env production
SECRET
favourites-password
```

`cloudeko destroy` deletes the values of its environment with the folder of the environment. Back up
`<DATA>/environments/` together with `<DATA>/kms/`. For more information, refer to
[Supervisor, artifacts and kms](../concepts/supervisor-artifacts-and-kms.md).
