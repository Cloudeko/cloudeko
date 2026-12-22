# Add an update button to an application

An application can offer its user an update button. The button calls the orchestrator service, which installs a new
version from the signed update feed while the application runs. This page adds updates to an application `hello`,
whose package `hello` is a folder that the workload serves.

## Declare the updates

1. Download the package from a URL that reads its version from a variable:

   ```yaml
   variables:
     hello-version: {type: string}

   artifacts:
     hello:
       url: https://example.com/hello/${var.hello-version}/hello.tar.gz
       strip: 1
   ```

   Set the first version in the values file of each environment, such as `hello-version: 1.0.0`, and run
   `cloudeko lock`.

2. Declare the feed, its key, and the package:

   ```yaml
   updates:
     feed: https://example.com/feed.json
     key: ed25519:oROzpdW2K6FF49zwi97wPOJVZ3HlIQm3ub2tnzgpGX0=
     packages:
       hello: {artifact: artifacts.hello, version: var.hello-version}
   ```

3. Give the workload the path of the socket of the service, `<RUNTIME>/cloudeko.sock`, in the runtime folder of the
   data folder. `${self.runtime}` is the runtime folder of the workload, `<RUNTIME>/<ENVIRONMENT>/<NAME>`:

   ```yaml
   workloads:
     hello:
       run: always
       command: [node, server.js]
       dir: ${artifacts.hello.dir}
       env:
         ORCHESTRATOR_SOCKET: ${self.runtime}/../../cloudeko.sock
       ready: {http: "http://127.0.0.1:8090/"}
   ```

   Each call names the environment, which the workload finds in the variable `CLOUDEKO_ENVIRONMENT`.

4. Publish the feed and its signature. For the format and the commands that sign it, refer to
   [Update feed](../reference/update-feed.md).

## Serve the orchestrator

After the apply, start the service of the data folder:

```sh
cloudeko serve
```

```txt
The orchestrator of every environment serves on <RUNTIME>/cloudeko.sock.
```

One service serves every environment of the data folder, in a project folder and in a bundle. It runs under the
supervisor until `cloudeko shutdown`. Run `cloudeko serve` again after each `cloudeko shutdown`.

## Call the service

The application sends HTTP requests with `Content-Type: application/json` to the socket. With `curl`, the steps look
like this.

1. List the updates when the page loads. Show the button when `versions` is not empty:

   ```sh
   curl -s --unix-socket "$ORCHESTRATOR_SOCKET" -H "Content-Type: application/json" \
     "http://localhost/v1/environments/$CLOUDEKO_ENVIRONMENT/updates"
   ```

   ```json
   {"packages":[{"name":"hello","installedVersion":"1.1.0","versions":[{"version":"1.2.0","notes":"A warmer greeting","digests":{"linux-x64":"sha256:37461de7b7ca7901e446c9708046858c61c70e1b6a6d69befee3cc99c9d7598d"}}]}]}
   ```

2. When the user presses the button, install the newest version, the first of `versions`:

   ```sh
   curl -s --unix-socket "$ORCHESTRATOR_SOCKET" -H "Content-Type: application/json" \
     -X POST "http://localhost/v1/environments/$CLOUDEKO_ENVIRONMENT/updates/hello:install" -d '{"version": "1.2.0"}'
   ```

   ```json
   {"id":"0d54d428-db80-4469-8487-6b405f064106","state":"OPERATION_STATE_RUNNING"}
   ```

3. Ask for the operation until its state is `OPERATION_STATE_SUCCEEDED` or `OPERATION_STATE_FAILED`:

   ```sh
   curl -s --unix-socket "$ORCHESTRATOR_SOCKET" -H "Content-Type: application/json" \
     "http://localhost/v1/environments/$CLOUDEKO_ENVIRONMENT/operations/0d54d428-db80-4469-8487-6b405f064106"
   ```

   ```json
   {"id":"0d54d428-db80-4469-8487-6b405f064106","state":"OPERATION_STATE_SUCCEEDED"}
   ```

The install runs in the orchestrator, so it continues when it replaces the process of the application itself, as it
does here: the new version of `hello` is a new folder, so the plan replaces the workload. The old process stops during
the install. When the new process starts, it lists the updates again.

To offer a way back, `POST /v1/environments/{environment}/updates/hello:rollback` with `{}` installs the version
before the installed one.

In a bundle, the install downloads a version that the bundle does not have through `cloudeko-artifacts`, and accepts
it only when its digest is the one that the feed lists.

## In Node.js

The `http` module of Node.js sends a request to a socket with `socketPath`:

```js
import http from "node:http";

export function callOrchestrator(method, path, body) {
  return new Promise((resolve, reject) => {
    const request = http.request({
      socketPath: process.env.ORCHESTRATOR_SOCKET,
      method,
      path,
      headers: {"Content-Type": "application/json"},
    }, response => {
      let text = "";
      response.on("data", chunk => text += chunk);
      response.on("end", () => response.statusCode === 200 ? resolve(JSON.parse(text)) : reject(new Error(text)));
    });
    request.on("error", reject);
    request.end(body === undefined ? undefined : JSON.stringify(body));
  });
}

const environment = process.env.CLOUDEKO_ENVIRONMENT;
const {packages} = await callOrchestrator("GET", `/v1/environments/${environment}/updates`);
const newest = packages.find(found => found.name === "hello").versions?.[0];
if (newest !== undefined) {
  const operation = await callOrchestrator("POST", `/v1/environments/${environment}/updates/hello:install`, {
    version: newest.version,
  });
  console.log(operation.id);
}
```

For every call and error, refer to [Orchestrator service](../reference/orchestrator-service.md).
