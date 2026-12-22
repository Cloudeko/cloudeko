import { serve } from '@hono/node-server';
import { serveStatic } from '@hono/node-server/serve-static';
import { Hono } from 'hono';
import { logger } from 'hono/logger';
import { join } from 'node:path';

function getVariable(name) {
  const value = process.env[name];
  if (!value) {
    console.error(`Variable '${name}' is not set.`);
    process.exit(1);
  }
  return value;
}

const port = Number(getVariable('PORT'));
const root = join(import.meta.dirname, 'public');

const app = new Hono();
app.get('/healthz', (c) => c.text('ok'));
app.use(logger());
app.use('/*', serveStatic({ root }));

serve({ fetch: app.fetch, port, hostname: '127.0.0.1' }, () => {
  console.log(`Frontend listens on port ${port}, and serves the page from ${root}.`);
});
