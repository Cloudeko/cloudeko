# Bundles and the lock

A bundle runs an application on a machine with no network and no build tools. It holds every file that the
application needs, each checked against a digest that you wrote down before: the lock.

## The lock

`cloudeko.lock` maps each URL that the project downloads to the SHA-256 digest of its content:

```json
{
  "http://127.0.0.1:8099/hello/1.0.0/hello.tar.gz" : "sha256:5c71756d391d9208c77a702c6ac1f1c525c3fb774b1cb309bf8a7209ee1f46a5"
}
```

`cloudeko lock` writes it. It evaluates the `url` of each artifact for every target and every environment, downloads
each URL once, and records its digest. Commit `cloudeko.lock` with `cloudeko.yaml`.

`cloudeko-artifacts` checks each download against the lock, and fails when the content differs. A plan fails while the
lock has no digest for a URL:

```txt
failed: cloudeko.lock has no sha256 of http://127.0.0.1:8099/hello/1.0.0/hello.tar.gz, which artifacts.hello downloads. Run cloudeko lock.
```

Run `cloudeko lock` again after you change a URL. A URL that reads an attribute of a resource, which is known only
after an apply, cannot be locked.

## The bundle

`cloudeko build` applies the builds and artifacts of a live environment on this machine, then writes the bundle for
the target of this machine. The bundle has:

- The project files: `cloudeko.yaml`, the values files, and `cloudeko.lock`
- The files of each URL artifact, in `artifacts/sha256/<HEX>/`, by their digest in the lock
- The files of each path artifact, and the outputs of each build, at their paths in the project
- The launchers, `services.yaml`, and `bin/` with `cloudeko` and its three services
- `bundle.json`, with the digest of each file
- An empty `data/`

In a bundle, `cloudeko` finds the files of a URL artifact by the digest of its URL in the lock, and does not download
them. A URL that the bundle does not have, such as a version that an update installs, is downloaded through
`cloudeko-artifacts`, which accepts the file only when its digest is the one in the lock or in the update feed.

A bundle runs only on the target that it was built for. It runs immutable environments, such as `staging` and
`production`, with the values of their values files and the secrets that you set on that machine.

For the layout, `bundle.json` and the archive, refer to [Bundle](../reference/bundle.md). To build and ship one,
refer to [Lock, build and ship a bundle](../how-to/lock-build-and-ship-a-bundle.md).

## Updates and bundles

An update installs a version that the update feed lists, and downloads its file by the digest that the feed lists. A
bundle has only the files of the versions in its lock. To change a version in a bundle, build and apply a new bundle.
For more information, refer to [Update feed](../reference/update-feed.md).
