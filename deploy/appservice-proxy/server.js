// Front door for ManiVault on Azure App Service: forwards every request to the VM that runs the app.
// BACKEND_URL is set in the Web App's settings (e.g. http://4.247.136.240).
const http = require('http');

const backend = new URL(process.env.BACKEND_URL || 'http://localhost');
const port = process.env.PORT || 8080;

http.createServer((req, res) => {
  const headers = { ...req.headers, host: backend.host };
  headers['x-forwarded-host'] = req.headers.host;
  headers['x-forwarded-proto'] = 'https';

  const upstream = http.request({
    hostname: backend.hostname,
    port: backend.port || 80,
    path: req.url,
    method: req.method,
    headers,
    timeout: 120000,
  }, (up) => {
    res.writeHead(up.statusCode, up.headers);
    up.pipe(res);
  });

  upstream.on('timeout', () => upstream.destroy(new Error('backend timeout')));
  upstream.on('error', (err) => {
    if (!res.headersSent) res.writeHead(502, { 'content-type': 'text/plain' });
    res.end('ManiVault backend is not reachable: ' + err.message);
  });
  req.pipe(upstream);
}).listen(port, () => console.log(`proxying :${port} -> ${backend.origin}`));
