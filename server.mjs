import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { execFile } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PORT = Number(process.env.PORT || 3000);
const HOST = '0.0.0.0';

const INDEX_HTML_PATH = path.join(__dirname, 'preview', 'index.html');
const STATUS_MD_PATH = path.join(__dirname, 'docs', 'STATUS.md');
const PARAM_STORE_PATH = path.join(__dirname, 'app', 'src', 'main', 'cpp', 'engine', 'ParamStore.h');
const CMAKE_PATH = path.join(__dirname, 'app', 'src', 'main', 'cpp', 'CMakeLists.txt');

function parseParams() {
  try {
    const content = fs.readFileSync(PARAM_STORE_PATH, 'utf8');
    const regex = /^\s+X\((\w+),\s*"([^"]+)",\s*([-\d.]+)f,\s*([-\d.]+)f,\s*([-\d.]+)f\)/gm;
    const params = [];
    let m;
    let id = 0;
    while ((m = regex.exec(content)) !== null) {
      params.push({
        id: id++,
        name: m[1],
        key: m[2],
        defaultVal: Number(m[3]),
        minVal: Number(m[4]),
        maxVal: Number(m[5]),
      });
    }
    return params;
  } catch {
    return [];
  }
}

function getProjectStatus() {
  let statusMd = '';
  let cppCount = 0;
  try {
    statusMd = fs.readFileSync(STATUS_MD_PATH, 'utf8');
  } catch {
    statusMd = 'docs/STATUS.md not found';
  }
  try {
    const cmake = fs.readFileSync(CMAKE_PATH, 'utf8');
    const matches = cmake.match(/[\w/]+\.cpp/g);
    cppCount = matches ? matches.length : 0;
  } catch {
    cppCount = 0;
  }
  const params = parseParams();
  return {
    name: 'Saturn',
    packageName: 'com.saturn.player',
    nativeLibrary: 'libsaturn_engine.so',
    cppSourceCount: cppCount,
    paramCount: params.length,
    params,
    statusMarkdown: statusMd,
  };
}

function sendJson(res, code, data) {
  const body = JSON.stringify(data);
  res.writeHead(code, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
  });
  res.end(body);
}

let testsRunning = false;

const server = http.createServer((req, res) => {
  const urlPath = (req.url || '/').split('?')[0];

  if (req.method === 'GET' && (urlPath === '/' || urlPath === '/index.html')) {
    try {
      const html = fs.readFileSync(INDEX_HTML_PATH, 'utf8');
      res.writeHead(200, {
        'Content-Type': 'text/html; charset=utf-8',
        'Cache-Control': 'no-store',
      });
      res.end(html);
    } catch {
      res.writeHead(500, { 'Content-Type': 'text/plain; charset=utf-8' });
      res.end('Preview UI missing.');
    }
    return;
  }

  if (req.method === 'GET' && urlPath === '/api/status') {
    sendJson(res, 200, getProjectStatus());
    return;
  }

  if (req.method === 'POST' && urlPath === '/api/run-tests') {
    if (testsRunning) {
      sendJson(res, 409, { ok: false, output: 'Host test suite is already running.' });
      return;
    }
    testsRunning = true;
    const start = Date.now();
    execFile(
      'bash',
      ['tests/run_all.sh'],
      { cwd: __dirname, timeout: 120000, maxBuffer: 1024 * 1024 },
      (err, stdout, stderr) => {
        testsRunning = false;
        const durationMs = Date.now() - start;
        const output = [stdout, stderr].filter(Boolean).join('\n').trim();
        sendJson(res, 200, {
          ok: !err,
          durationMs,
          output: output || (err ? err.message : 'No output'),
        });
      }
    );
    return;
  }

  if (req.method === 'GET' && urlPath === '/healthz') {
    sendJson(res, 200, { ok: true });
    return;
  }

  res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' });
  res.end('Not found');
});

server.listen(PORT, HOST, () => {
  console.log(`Saturn preview workbench listening on http://${HOST}:${PORT}`);
});
