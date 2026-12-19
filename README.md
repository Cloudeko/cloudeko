# Cloudeko

One tool to develop, package and run an application made of services on one machine, without containers:

- `cloudeko dev` builds what changed, starts every service, connects them, and shows their state and logs.
- `cloudeko build --target linux-x64` makes a bundle with the application, every binary it runs and every runtime,
  pinned by digest. A server runs it with no internet.
- `./cloudeko apply --env production` starts the bundle on a server, and changes it in place when its values change.

It runs its services through the other cloudeko projects: `cloudeko-supervisor` runs the processes,
`cloudeko-artifacts` downloads and keeps the files, and `cloudeko-kms` keeps the secrets.

Nothing works yet.

## License

[Apache License 2.0](LICENSE)
