# Update feed

The update feed lists the versions of the packages of an application. `cloudeko` reads it from the URL of
`updates.feed` in `cloudeko.yaml`, and its signature from the same URL with `.sig` added. It uses the feed only when
the signature matches `updates.key`.

## The feed

The feed is a JSON object with the key `packages`. It maps the name of each package to its versions, newest first:

```json
{
  "packages": {
    "hello": [
      {"version": "1.1.0", "notes": "A new greeting",
       "targets": {"linux-x64": {"sha256": "0933657a59a6249554341776d4c4f5ed186013d0bbb6e705f956d98c01949eaf"}}},
      {"version": "1.0.0",
       "targets": {"linux-x64": {"sha256": "5c71756d391d9208c77a702c6ac1f1c525c3fb774b1cb309bf8a7209ee1f46a5"}}}
    ]
  }
}
```

| Key                         | Required | What it is                                                                   |
| --------------------------- | -------- | ---------------------------------------------------------------------------- |
| `packages`                  | Yes      | Each package, by the name it has in `updates.packages`                       |
| `version`                   | Yes      | The version. It has only letters, digits, `.`, `+`, `_` and `-`              |
| `notes`                     | No       | The notes of the version, which `cloudeko update list` prints                |
| `targets`                   | Yes      | The file of the version for each target, by the name of the target, such as `linux-x64` |
| `targets.<TARGET>.sha256`   | Yes      | The SHA-256 digest of the file, in 64 lowercase hexadecimal digits           |

A package of `updates.packages` that the feed does not list has no versions. A package of the feed that
`updates.packages` does not list is left out.

## How an install uses the feed

A package names an artifact and a variable in `cloudeko.yaml`:

```yaml
artifacts:
  hello:
    url: https://example.com/hello/${var.hello-version}/hello.tar.gz
    strip: 1

updates:
  feed: https://example.com/feed.json
  key: ed25519:oROzpdW2K6FF49zwi97wPOJVZ3HlIQm3ub2tnzgpGX0=
  packages:
    hello: {artifact: artifacts.hello, version: var.hello-version}
```

To install `1.1.0`, `cloudeko` sets `hello-version` to `1.1.0`, and accepts the file at the URL of the artifact when
its digest is the one that the feed lists for the target of the machine. It does not need the URL in
`cloudeko.lock`. Each later plan of the environment keeps the installed version as the value of the variable. The state
keeps the installed version and the version before it, which `rollback` installs.

## The signature

The signature is at `<FEED_URL>.sig`. It is the Ed25519 signature of the exact bytes of the feed, in base64.

`updates.key` is `ed25519:` and the public key, in base64: the 32 bytes of the raw Ed25519 public key.

To make a key pair with OpenSSL, and print the value of `updates.key`:

```sh
openssl genpkey -algorithm ed25519 -out feed-key.pem
echo "ed25519:$(openssl pkey -in feed-key.pem -pubout -outform DER | tail -c 32 | base64)"
```

To sign a feed:

```sh
openssl pkeyutl -sign -rawin -inkey feed-key.pem -in feed.json | base64 -w0 > feed.json.sig
```

Publish `feed.json` and `feed.json.sig` together. Keep `feed-key.pem` secret.

## Errors

`cloudeko` reads the feed and its signature each time it lists, plans or installs an update. It fails when it cannot
download either file, and when the signature does not match:

```txt
The signature of the update feed http://127.0.0.1:8099/feed.json does not match the key of updates.
```

```txt
The signature of the update feed http://127.0.0.1:8099/feed.json cannot be checked against the key of updates: signature length invalid
```

A feed that does not follow the format fails with `The update feed <FEED_URL> is not a feed:` and the problem.
