// Runs server.js as the engine does, with PORT and WEATHER_URL, in front of a weather service of the test.
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { once } from 'node:events';
import { createServer } from 'node:http';
import { after, before, test } from 'node:test';

const weather = createServer((request, response) => {
  response.setHeader('content-type', 'application/json');
  response.end(JSON.stringify({ url: request.url, forwardedHost: request.headers['x-forwarded-host'] }));
});
let frontend;
let address;

async function pickPort() {
  const server = createServer().listen(0, '127.0.0.1');
  await once(server, 'listening');
  const { port } = server.address();
  server.close();
  return port;
}

async function startFrontend(weatherUrl) {
  const port = await pickPort();
  const child = spawn(process.execPath, ['server.js'], {
    cwd: import.meta.dirname,
    env: { ...process.env, PORT: String(port), WEATHER_URL: weatherUrl },
    stdio: ['ignore', 'pipe', 'inherit'],
  });
  await new Promise((resolve) => {
    child.stdout.on('data', (chunk) => {
      if (chunk.toString().includes('Frontend listens')) {
        resolve();
      }
    });
  });
  return { child, address: `127.0.0.1:${port}` };
}

before(async () => {
  weather.listen(0, '127.0.0.1');
  await once(weather, 'listening');
  ({ child: frontend, address } = await startFrontend(`http://127.0.0.1:${weather.address().port}`));
});

after(() => {
  frontend.kill();
  weather.close();
});

test('forwards /api to the weather service, with the query and the host it was called at', async () => {
  const response = await fetch(`http://${address}/api/weather?latitude=50.08&longitude=14.42`);

  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { url: '/weather?latitude=50.08&longitude=14.42', forwardedHost: address });
});

test('serves the page', async () => {
  const response = await fetch(`http://${address}/`);

  assert.equal(response.status, 200);
  assert.match(await response.text(), /<html/);
});

test('answers 502 when the weather service does not answer', async () => {
  const stopped = await startFrontend(`http://127.0.0.1:${await pickPort()}`);
  try {
    const response = await fetch(`http://${stopped.address}/api/weather`);

    assert.equal(response.status, 502);
    assert.match(await response.text(), /The weather service at .* did not answer/);
  } finally {
    stopped.child.kill();
  }
});
