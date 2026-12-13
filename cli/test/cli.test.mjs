import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { cp, mkdtemp, readFile, readdir, rm, stat, writeFile } from 'node:fs/promises';
import { createServer } from 'node:http';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { once } from 'node:events';
import { test } from 'node:test';
import { build } from 'esbuild';

const token = 'test-token-do-not-print';
const secret = 'test-password-do-not-print';

async function runCli(entry, args, { env, cwd, stdin = '' }) {
  const child = spawn(process.execPath, [entry, ...args, ...(args.includes('--help') ? [] : ['--json'])], { env, cwd });
  let stdout = '', stderr = '';
  child.stdout.setEncoding('utf8').on('data', chunk => { stdout += chunk; });
  child.stderr.setEncoding('utf8').on('data', chunk => { stderr += chunk; });
  child.stdin.end(stdin);
  const [exit] = await once(child, 'close');
  return { exit, stdout, stderr };
}

test('CLI sends typed requests, protects credentials and confirms mutations', async t => {
  const dir = await mkdtemp(join(tmpdir(), 'blog-cli-test-'));
  let requests = [];
  const server = createServer(async (req, res) => {
    const chunks = [];
    for await (const chunk of req) chunks.push(chunk);
    const body = Buffer.concat(chunks).toString();
    requests.push({ method: req.method, url: req.url, token: req.headers['blog-token'], body });
    const json = (value, status = 200) => res.writeHead(status, { 'Content-Type': 'application/json' }).end(JSON.stringify(value));
    if (req.url === '/api/auth/login') return json({ token });
    if (req.url === '/api/public/site/stats/stream') {
      res.writeHead(200, { 'Content-Type': 'text/event-stream' });
      res.write(': heartbeat\r\ndata:{"articles":1}\r\n\r\n');
      res.on('close', () => res.end());
      return;
    }
    if (req.url === '/api/public/music/abc') return res.writeHead(200, { 'Content-Type': 'audio/flac' }).end('fLaC');
    if (req.url === '/api/admin/diagnostics') return req.headers['blog-token'] === token
      ? json({ database: 'UP', databaseType: 'sqlite' }) : json({ message: 'Unauthorized' }, 401);
    if (req.url === '/api/admin/dashboard') return res.writeHead(302, { Location: '/not-followed' }).end();
    if (req.url === '/api/admin/profile/logout') return json({ code: 200 });
    return json({ id: 42, status: 'DRAFT' });
  });
  server.listen(0, '127.0.0.1');
  await once(server, 'listening');
  t.after(async () => { server.closeAllConnections(); await new Promise(resolve => server.close(resolve)); await rm(dir, { recursive: true, force: true }); });
  const url = `http://127.0.0.1:${server.address().port}`;
  const sessionDir = join(dir, 'sessions');
  await cp('dist', join(dir, 'cli', 'dist'), { recursive: true });
  await writeFile(join(dir, 'cli', 'package.json'), '{"type":"module"}');
  const env = { ...process.env, BLOG_CONFIG_DIR: sessionDir, BLOG_URL: url, BLOG_TOKEN: '' };
  const cli = (args, stdin = '') => runCli(join(dir, 'cli', 'dist', 'index.js'), args, { env, stdin });
  const unauth = await cli(['profile', 'get']);
  assert.equal(unauth.exit, 1);
  assert.equal(requests.length, 0);
  const login = await cli(['auth', 'login', '--username', 'admin', '--password-stdin'], `${secret}\n`);
  assert.equal(login.exit, 0, login.stderr);
  assert.deepEqual(JSON.parse(login.stdout), { authenticated: true, site: url });
  assert(!login.stdout.includes(token) && !login.stderr.includes(secret));
  assert.equal(JSON.parse(requests[0].body).password, secret);
  const [session] = await readdir(sessionDir);
  if (process.platform !== 'win32') assert.equal((await stat(join(sessionDir, session))).mode & 0o777, 0o600);

  const markdown = join(dir, 'example.md');
  await writeFile(markdown, '# Draft\n');
  const draft = await cli(['article', 'create', '--title', 'Draft', '--file', markdown, '--category-id', '2', '--tag-ids', '3,4']);
  assert.equal(draft.exit, 0, draft.stderr);
  assert.deepEqual(JSON.parse(requests.at(-1).body), { title: 'Draft', content: '# Draft\n', categoryId: 2, tagIds: [3, 4] });
  assert.equal(requests.at(-1).token, token);
  const before = requests.length;
  for (const args of [['article', 'publish', '42'], ['tag', 'delete', '42'], ['music', 'upload', '--file', markdown], ['article', 'preview', '../publish']]) {
    assert.equal((await cli(args)).exit, 1, args.join(' '));
  }
  assert.equal(requests.length, before);
  assert.equal((await cli(['article', 'publish', '42', '--pinned', 'true', '--yes'])).exit, 0);
  assert.equal(requests.at(-1).url, '/api/admin/articles/42/publish?pinned=true');
  assert.equal((await cli(['public', 'articles', '--category-id', '2'])).exit, 0);
  assert.equal(requests.at(-1).url, '/api/public/articles?categoryId=2');
  assert.equal(requests.at(-1).token, undefined);
  const diagnostics = await cli(['diagnostics']);
  assert.equal(diagnostics.exit, 0, diagnostics.stderr);
  assert.deepEqual(JSON.parse(diagnostics.stdout), { database: 'UP', databaseType: 'sqlite' });
  assert.equal(requests.at(-1).url, '/api/admin/diagnostics');
  assert.equal(requests.at(-1).token, token);
  const blocked = await cli(['dashboard']);
  assert.equal(blocked.exit, 1);
  assert.equal(JSON.parse(blocked.stderr).status, 302);
  assert(!requests.some(request => request.url === '/not-followed'));
  const stream = await cli(['public', 'watch', '--count', '1']);
  assert.deepEqual(JSON.parse(stream.stdout), { articles: 1 });
  const download = join(dir, 'audio.flac');
  assert.equal((await cli(['public', 'music', 'abc', '--out', download])).exit, 0);
  assert.equal((await cli(['public', 'music', 'abc', '--out', download])).exit, 1);
  assert.equal(await readFile(download, 'utf8'), 'fLaC');
  const backupPath = join(dir, 'backup.zip');
  assert.equal((await cli(['backup', 'create', '--out', backupPath])).exit, 1);
  const backup = await cli(['backup', 'create', '--out', backupPath, '--yes']);
  assert.equal(backup.exit, 0, backup.stderr);
  assert.equal(requests.at(-1).url, '/api/admin/backups?confirm=true');
  const restorePath = join(dir, 'backup-input.zip');
  await writeFile(restorePath, 'backup-package');
  const beforeRestore = requests.length;
  assert.equal((await cli(['backup', 'restore', '--file', restorePath])).exit, 1);
  assert.equal(requests.length, beforeRestore);
  const restore = await cli(['backup', 'restore', '--file', restorePath, '--yes']);
  assert.equal(restore.exit, 0, restore.stderr);
  assert.equal(requests.at(-1).url, '/api/admin/backups/restore?confirm=true');
  const beforeRules = requests.length;
  assert.equal((await cli(['comment', 'rules-disable'])).exit, 1);
  assert.equal(requests.length, beforeRules);
  assert.equal((await cli(['comment', 'rules-disable', '--yes'])).exit, 0);
  assert.equal(requests.at(-1).url, '/api/admin/comments/keyword-rules/disable');
  assert.equal((await cli(['public', 'preview', 'abc_def-123'])).exit, 0);
  assert.equal(requests.at(-1).url, '/api/public/preview/abc_def-123');
  assert.equal((await cli(['auth', 'logout'])).exit, 0);
  await assert.rejects(stat(join(sessionDir, session)), { code: 'ENOENT' });
});

test('Bundled Skill CLI validates .env before sending requests and binds credentials to the configured site', async t => {
  const dir = await mkdtemp(join(tmpdir(), 'blog-skill-test-'));
  const requests = [];
  const server = createServer(async (req, res) => {
    const chunks = [];
    for await (const chunk of req) chunks.push(chunk);
    const body = Buffer.concat(chunks).toString();
    requests.push({ path: req.url, method: req.method, token: req.headers['blog-token'], body });
    res.setHeader('Content-Type', 'application/json');
    if (req.url === '/api/auth/login') {
      if (JSON.parse(body).username === 'reject') {
        res.writeHead(401).end(JSON.stringify({ message: secret }));
      } else {
        res.end(JSON.stringify({ token }));
      }
    } else if (req.url === '/api/admin/profile') {
      if (req.headers['blog-token'] === 'redirect-token') return res.writeHead(302, { Location: '/not-followed' }).end();
      if (req.headers['blog-token'] === 'malformed-profile-token') return res.end(JSON.stringify({ message: secret }));
      if (req.headers['blog-token'] !== token) return res.writeHead(401).end(JSON.stringify({ message: secret }));
      res.end(JSON.stringify({ id: 1, username: 'private-profile', email: 'private-profile@example.invalid' }));
    } else if (req.url === '/api/admin/categories' && req.headers['blog-token'] === 'stale-file-token') {
      res.writeHead(401).end(JSON.stringify({ message: secret }));
    } else {
      res.end(JSON.stringify({ site: 'mock' }));
    }
  });
  server.listen(0, '127.0.0.1');
  await once(server, 'listening');
  t.after(async () => { server.closeAllConnections(); await new Promise(resolve => server.close(resolve)); await rm(dir, { recursive: true, force: true }); });
  const port = server.address().port;
  const site = `http://127.0.0.1:${port}`;
  const skillEnv = join(dir, 'skill', '.env');
  const entry = join(dir, 'skill', 'cli', 'blog.mjs');
  await build({ entryPoints: ['dist/index.js'], bundle: true, platform: 'node', target: 'node22.18', format: 'esm', outfile: entry });
  const env = { ...process.env, BLOG_CONFIG_DIR: join(dir, 'sessions'), BLOG_TOKEN: '' };
  delete env.BLOG_URL;
  const cli = (args, overrides = {}, stdin = '') => runCli(entry, args, { cwd: dir, env: { ...env, ...overrides }, stdin });
  async function fails(args, pattern, overrides) {
    const before = requests.length;
    const result = await cli(args, overrides);
    assert.equal(result.exit, 1, result.stdout);
    assert.match(JSON.parse(result.stderr).error, pattern);
    assert.equal(requests.length, before);
  }

  await cp('../skills/.env.example', join(dir, 'skill', '.env.example'));
  await writeFile(join(dir, '.env'), `BLOG_URL=${site}\n`);
  assert.equal((await cli(['--help'])).exit, 0);
  await fails(['public', 'site'], /Missing site URL.*\.env\.example/);
  await cp(join(dir, 'skill', '.env.example'), skillEnv);
  await fails(['public', 'site'], /Missing site URL.*BLOG_URL/);
  await writeFile(skillEnv, `BLOG_URL=${site}/admin\n`);
  await fails(['public', 'site'], /origin without a path/);
  assert.equal((await cli(['public', 'site'], { BLOG_URL: site })).exit, 0);
  assert.equal((await cli(['public', 'site', '--url', site], { BLOG_URL: 'invalid' })).exit, 0);

  await writeFile(skillEnv, `BLOG_URL=${site}\n`);
  const publicSite = await cli(['public', 'site']);
  assert.equal(publicSite.exit, 0, publicSite.stderr);
  assert.equal(requests.at(-1).body, '');
  await fails(['config', 'check'], /No administrator credential.*BLOG_TOKEN.*node cli\/blog\.mjs auth login/);
  await fails(['auth', 'login'], /Missing BLOG_USERNAME/);
  await writeFile(skillEnv, `BLOG_URL=${site}\nBLOG_USERNAME=admin\nBLOG_PASSWORD=\n`);
  await fails(['auth', 'login'], /Missing BLOG_PASSWORD/);

  await writeFile(skillEnv, `BLOG_URL=${site}\nBLOG_TOKEN=${token}\n`);
  const check = await cli(['config', 'check']);
  assert.equal(check.exit, 0, check.stderr);
  assert.deepEqual(JSON.parse(check.stdout), { authenticated: true, site, source: 'dotenv' });
  assert.deepEqual(requests.at(-1), { method: 'GET', path: '/api/admin/profile', token, body: '' });
  assert.equal((await cli(['category', 'list'])).exit, 0);
  assert.equal(requests.at(-1).token, token);
  assert.equal((await cli(['public', 'site'])).exit, 0);
  assert.equal(requests.at(-1).token, undefined);
  await fails(['config', 'check', '--url', `http://localhost:${port}`], /BLOG_TOKEN.*node cli\/blog\.mjs auth login/);
  await fails(['category', 'list'], /No administrator credential/, { BLOG_URL: `http://localhost:${port}` });
  assert.deepEqual(JSON.parse((await cli(['config', 'check'], { BLOG_TOKEN: token })).stdout),
    { authenticated: true, site, source: 'environment' });
  const badToken = await cli(['config', 'check'], { BLOG_TOKEN: 'stale-token' });
  assert.equal(badToken.exit, 1);
  assert.equal(JSON.parse(badToken.stderr).status, 401);
  assert.match(badToken.stderr, /node cli\/blog\.mjs auth login/);
  assert(!badToken.stderr.includes(secret) && !badToken.stderr.includes('stale-token'));
  await fails(['config', 'check'], /Invalid BLOG_TOKEN/, { BLOG_TOKEN: 'not\na-token' });
  const redirected = await cli(['config', 'check'], { BLOG_TOKEN: 'redirect-token' });
  assert.equal(redirected.exit, 1);
  assert.equal(JSON.parse(redirected.stderr).status, 302);
  assert(!requests.some(request => request.path === '/not-followed'));
  const malformed = await cli(['config', 'check'], { BLOG_TOKEN: 'malformed-profile-token' });
  assert.equal(malformed.exit, 1);
  assert.match(malformed.stderr, /Expected an administrator profile/);
  assert(!malformed.stderr.includes(secret));
  assert(!requests.some(request => request.path === '/api/auth/login'));

  const password = `${secret} # spaces`;
  await writeFile(skillEnv, `BLOG_URL=${site}\nBLOG_USERNAME=admin\nBLOG_PASSWORD="${password}"\n`);
  await fails(['auth', 'login', '--url', `http://localhost:${port}`], /Set BLOG_URL in \.env/);
  await fails(['auth', 'login'], /Set BLOG_URL in \.env/, { BLOG_URL: `http://localhost:${port}` });
  await fails(['auth', 'login', '--url', 'http://blog.example.com'], /Use HTTPS/);
  const login = await cli(['auth', 'login']);
  assert.equal(login.exit, 0, login.stderr);
  assert.deepEqual(JSON.parse(login.stdout), { authenticated: true, site });
  assert.deepEqual(JSON.parse(requests.at(-1).body), { username: 'admin', password });
  assert(!login.stdout.includes(secret) && !login.stdout.includes(token));
  const cached = await cli(['config', 'check']);
  assert.equal(cached.exit, 0, cached.stderr);
  assert.deepEqual(JSON.parse(cached.stdout), { authenticated: true, site, source: 'session' });
  const [session] = await readdir(env.BLOG_CONFIG_DIR);
  const sessionFile = join(env.BLOG_CONFIG_DIR, session);
  const saved = await readFile(sessionFile, 'utf8');
  await writeFile(sessionFile, JSON.stringify({ origin: site, token: 'expired-token' }));
  const expired = await cli(['config', 'check']);
  assert.equal(expired.exit, 1);
  assert.equal(JSON.parse(expired.stderr).status, 401);
  assert.equal(JSON.parse(await readFile(sessionFile, 'utf8')).token, 'expired-token');
  await writeFile(sessionFile, saved);
  await writeFile(skillEnv, `BLOG_URL=${site}\nBLOG_TOKEN=stale-file-token\nBLOG_USERNAME=admin\n`);
  const staleFile = await cli(['category', 'list']);
  assert.equal(staleFile.exit, 1, staleFile.stdout);
  assert.equal(JSON.parse(staleFile.stderr).status, 401);
  assert.equal(await readFile(sessionFile, 'utf8'), saved);

  const stdinLogin = await cli(['auth', 'login', '--password-stdin'], {}, 'stdin-password\n');
  assert.equal(stdinLogin.exit, 0, stdinLogin.stderr);
  assert.deepEqual(JSON.parse(requests.at(-1).body), { username: 'admin', password: 'stdin-password' });

  await writeFile(skillEnv, `BLOG_URL=${site}\nBLOG_USERNAME=reject\nBLOG_PASSWORD=${secret}\n`);
  const rejected = await cli(['auth', 'login']);
  assert.equal(rejected.exit, 1);
  assert.equal(JSON.parse(rejected.stderr).status, 401);
  assert(!rejected.stderr.includes(secret));
});
