# Build the native image

The native binary `cloudeko` builds with Mandrel 25, in the Mandrel builder image. The image has no Maven, so the
command mounts the Maven and the `~/.m2` folder of your machine. `assemble.sh` then puts the binary in a release
folder, with the launchers and the three services.

1. Install Docker, Java 25 and Maven 3.9 or later.

2. The build reads `cloudeko-parent` and the APIs of the three services from GitHub Packages, which needs a token to
   read. Add a server with the id `github` and a token that can read packages to your `~/.m2/settings.xml`.

3. In the folder of the project, run:

   ```sh
   maven="$(dirname "$(dirname "$(readlink -f "$(command -v mvn)")")")"
   docker run --rm --init --user "$(id -u):$(id -g)" -e HOME=/home/build \
     -v "$HOME/.m2:/home/build/.m2" -v "$maven:/opt/maven:ro" -v "$PWD:$PWD" -w "$PWD" \
     --entrypoint /opt/maven/bin/mvn quay.io/quarkus/ubi9-quarkus-mandrel-builder-image:25.0.5.1-Final-java25 \
     -Duser.home=/home/build -Pnative package -pl cloudeko-dist -am -DskipTests
   ```

   The binary is `cloudeko-dist/target/cloudeko`. It runs on Linux, on the architecture of your machine.

4. Assemble the release folder for the platform of your machine, `linux-x64` or `linux-arm64`:

   ```sh
   cloudeko-dist/assemble.sh linux-x64
   ```

   `assemble.sh` downloads `cloudeko-supervisor`, `cloudeko-artifacts` and `cloudeko-kms` from their releases, at the
   versions that `pom.xml` sets. It writes `cloudeko-dist/target/cloudeko-linux-x64/` and
   `cloudeko-dist/target/cloudeko-linux-x64.tar.gz`, and prints:

   ```txt
   Assembled <PROJECT>/cloudeko-dist/target/cloudeko-linux-x64 and its archive.
   ```

5. Run a project with the launcher of that folder:

   ```sh
   cloudeko-dist/target/cloudeko-linux-x64/cloudeko --project examples/weather dev
   ```

A binary for Windows builds only on Windows. With Mandrel 25 installed as the JDK, and the Microsoft C++ build tools
that native-image needs, run in the folder of the project:

```sh
mvn -Pnative package -pl cloudeko-dist -am -DskipTests
```

Then run `cloudeko-dist/assemble.sh windows-x64` in a shell that has `curl`, `unzip` and `7z`.
