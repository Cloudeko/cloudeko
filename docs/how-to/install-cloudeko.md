# Install cloudeko

Each release of `cloudeko` has an archive for each platform, with a folder that has the launcher, `services.yaml`,
and `bin/` with `cloudeko` and its three services:

| Platform       | Archive                       | Folder                 | Launcher       |
| -------------- | ----------------------------- | ---------------------- | -------------- |
| Linux on x64   | `cloudeko-linux-x64.tar.gz`   | `cloudeko-linux-x64`   | `cloudeko`     |
| Linux on arm64 | `cloudeko-linux-arm64.tar.gz` | `cloudeko-linux-arm64` | `cloudeko`     |
| Windows on x64 | `cloudeko-windows-x64.zip`    | `cloudeko-windows-x64` | `cloudeko.ps1` |

## Linux

1. Download the archive of the latest release, and unpack it:

   ```sh
   curl -LO https://github.com/Cloudeko/cloudeko/releases/latest/download/cloudeko-linux-x64.tar.gz
   tar -xzf cloudeko-linux-x64.tar.gz
   ```

2. Add the folder to `PATH`, such as in `~/.profile`:

   ```sh
   export PATH="$HOME/cloudeko-linux-x64:$PATH"
   ```

   The launcher finds `bin/` next to itself. Add the folder to `PATH`, and do not link the launcher from another
   folder.

3. Check that it runs:

   ```sh
   cloudeko --help
   ```

## Windows

1. Download `cloudeko-windows-x64.zip` from the latest release at
   [github.com/Cloudeko/cloudeko/releases](https://github.com/Cloudeko/cloudeko/releases), and unpack it:

   ```powershell
   Expand-Archive cloudeko-windows-x64.zip -DestinationPath $HOME
   ```

2. Run the launcher:

   ```powershell
   & "$HOME\cloudeko-windows-x64\cloudeko.ps1" --help
   ```

## What runs

The first command in a project folder starts `cloudeko-supervisor`, `cloudeko-kms` and `cloudeko-artifacts`, with
their data in `.cloudeko/` of the project. They keep running until `cloudeko shutdown`. For more information, refer to
[Supervisor, artifacts and kms](../concepts/supervisor-artifacts-and-kms.md).

To build `cloudeko` from source, refer to [Build the native image](build-the-native-image.md).
