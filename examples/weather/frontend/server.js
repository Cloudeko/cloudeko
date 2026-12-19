// The weather page: the files of public/, and the weather API under /api, forwarded to the weather service.
// It reads two variables: PORT, the port to listen on, and WEATHER_URL, the URL of the weather service, such as
// http://127.0.0.1:41000. It writes a line for each request it answers, except the probes on /healthz.
import { serve } from '@hono/node-server';
import { serveStatic } from '@hono/node-server/serve-static';
import { Hono } from 'hono';
import { logger } from 'hono/logger';
import { proxy } from 'hono/proxy';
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
const weather = getVariable('WEATHER_URL');

const app = new Hono();
app.get('/healthz', (c) => c.text('ok'));
app.use(logger());
app.all('/api/*', async (c) => {
  const url = new URL(c.req.url);
  const target = `${weather}${url.pathname.slice('/api'.length)}${url.search}`;
  try {
    return await proxy(target, { ...c.req, headers: { ...c.req.header(), 'X-Forwarded-Host': c.req.header('host') } });
  } catch (error) {
    console.error(`The weather service at ${weather} did not answer ${c.req.method} ${url.pathname}: ${error.cause ?? error}`);
    return c.text(`The weather service at ${weather} did not answer.\n`, 502);
  }
});
app.use('/*', serveStatic({ root: join(import.meta.dirname, 'public') }));

serve({ fetch: app.fetch, port, hostname: '127.0.0.1' }, () => {
  console.log(`Frontend listens on port ${port} and forwards /api to the weather service at ${weather}.`);
});
