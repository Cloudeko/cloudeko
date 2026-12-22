import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { once } from 'node:events';
import { createServer } from 'node:http';
import { join } from 'node:path';
import { test } from 'node:test';

const SERVER = join(import.meta.dirname, 'dist', 'server.js');

async function pickPort() {
  const server = createServer().listen(0, '127.0.0.1');
  await once(server, 'listening');
  const { port } = server.address();
  server.close();
  return port;
}

async function startFrontend(t) {
  const port = await pickPort();
  const child = spawn(process.execPath, [SERVER], {
    env: { ...process.env, PORT: String(port), NO_COLOR: '1' },
    stdio: ['ignore', 'pipe', 'ignore'],
  });
  t.after(() => child.kill());
  let output = '';
  await new Promise((resolve) => {
    child.stdout.on('data', (chunk) => {
      output += chunk;
      if (output.includes('Frontend listens')) {
        resolve();
      }
    });
  });
  return { address: `127.0.0.1:${port}`, output };
}

test('serves the page', async (t) => {
  const { address } = await startFrontend(t);

  const response = await fetch(`http://${address}/`);

  assert.equal(response.status, 200);
  assert.equal(response.headers.get('content-type'), 'text/html; charset=utf-8');
  assert.match(await response.text(), /<script type="module" src="app.js"><\/script>/);
});

test('serves the bundled script, which calls the weather service', async (t) => {
  const { address } = await startFrontend(t);

  const response = await fetch(`http://${address}/app.js`);

  assert.equal(response.status, 200);
  assert.equal(response.headers.get('content-type'), 'text/javascript; charset=utf-8');
  const script = await response.text();
  assert.ok(script.includes('application/grpc-web'));
  assert.ok(!/^import /m.test(script));
});

test('serves the style sheet', async (t) => {
  const { address } = await startFrontend(t);

  const response = await fetch(`http://${address}/style.css`);

  assert.equal(response.status, 200);
  assert.equal(response.headers.get('content-type'), 'text/css; charset=utf-8');
  assert.match(await response.text(), /--hue/);
});

test('serves its health', async (t) => {
  const { address } = await startFrontend(t);

  const response = await fetch(`http://${address}/healthz`);

  assert.equal(response.status, 200);
  assert.equal(await response.text(), 'ok');
});

test('names the folder that it serves when it starts', async (t) => {
  const { address, output } = await startFrontend(t);

  assert.equal(output, `Frontend listens on port ${address.split(':')[1]}, and serves the page from `
    + `${join(import.meta.dirname, 'dist', 'public')}.\n`);
});

for (const path of ['/nothing', '/api/weather?latitude=50.08&longitude=14.42', '/events', '/server.js']) {
  test(`responds to ${path} with not found`, async (t) => {
    const { address } = await startFrontend(t);

    const response = await fetch(`http://${address}${path}`);

    assert.equal(response.status, 404);
  });
}

test('fails without the port', async () => {
  const child = spawn(process.execPath, [SERVER], {
    env: { ...process.env, PORT: '' },
    stdio: ['ignore', 'ignore', 'pipe'],
  });
  let errors = '';
  child.stderr.on('data', (chunk) => {
    errors += chunk;
  });

  const [code] = await once(child, 'exit');

  assert.equal(code, 1);
  assert.equal(errors, "Variable 'PORT' is not set.\n");
});
