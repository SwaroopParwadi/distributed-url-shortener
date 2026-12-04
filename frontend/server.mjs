import { createServer, request as httpRequest } from 'node:http';
import { request as httpsRequest } from 'node:https';
import { readFileSync } from 'node:fs';

const backend = new URL(process.env.BACKEND_URL || 'http://127.0.0.1:8080');
if (!['http:', 'https:'].includes(backend.protocol) || backend.pathname !== '/' ||
    backend.search || backend.hash || backend.username || backend.password) {
  throw new Error('BACKEND_URL must be an HTTP(S) origin.');
}

const assets = new Map([
  ['/', ['index.html', 'text/html']],
  ['/styles.css', ['styles.css', 'text/css']],
  ['/app.js', ['app.js', 'text/javascript']],
].map(([path, [name, type]]) => [
  path, { data: readFileSync(new URL('./public/' + name, import.meta.url)), type },
]));

const requestApi = backend.protocol === 'https:' ? httpsRequest : httpRequest;

createServer((req, res) => {
  const path = req.url.split('?')[0];
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('Cache-Control', 'no-store');
  res.setHeader('Content-Security-Policy', "default-src 'self'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'");

  if (path.startsWith('/api/')) {
    const headers = {};
    for (const name of ['authorization', 'content-type', 'content-length', 'accept']) {
      if (req.headers[name]) headers[name] = req.headers[name];
    }

    const upstream = requestApi(backend, { path: req.url, method: req.method, headers }, response => {
      res.writeHead(response.statusCode, {
        'Content-Type': response.headers['content-type'] || 'application/octet-stream',
      });
      response.on('error', () => res.destroy());
      response.pipe(res);
    });

    upstream.setTimeout(15_000, () => upstream.destroy(new Error('Backend timed out')));
    upstream.on('error', () => {
      if (res.headersSent) return res.destroy();
      res.writeHead(502, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ message: 'Cannot reach the backend. Check that Spring Boot is running.' }));
    });
    res.on('close', () => { if (!res.writableEnded) upstream.destroy(); });
    req.pipe(upstream);
    return;
  }

  const asset = assets.get(path);
  if (!asset || !['GET', 'HEAD'].includes(req.method)) {
    res.writeHead(404).end();
    return;
  }

  res.writeHead(200, { 'Content-Type': asset.type + '; charset=utf-8' });
  res.end(req.method === 'HEAD' ? undefined : asset.data);
}).listen(Number(process.env.FRONTEND_PORT || 5173), '127.0.0.1', function () {
  console.log('Frontend running at http://127.0.0.1:' + this.address().port);
});
