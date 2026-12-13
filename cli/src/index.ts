#!/usr/bin/env node
import { openAsBlob } from 'node:fs';
import { open, readFile, rm } from 'node:fs/promises';
import { basename } from 'node:path';
import { createInterface } from 'node:readline';
import { Readable } from 'node:stream';
import { pipeline } from 'node:stream/promises';
import type { ReadableStream } from 'node:stream/web';
import { parseArgs } from 'node:util';
import { commands, type Operation } from './commands.js';
import { configuredPassword, configuredSite, configuredToken, configuredUsername, readConfig } from './config.js';
import { CliError, clearSession, credentialFor, passwords, requireSecureAuth, saveToken } from './session.js';
import type { Credential } from './session.js';

type Options = Record<string, string | boolean | undefined>;
type Json = Record<string, unknown>;
const common = { url: { type: 'string' }, json: { type: 'boolean' }, help: { type: 'boolean', short: 'h' } } as const;
const isObject = (value: unknown): value is Json => value !== null && typeof value === 'object' && !Array.isArray(value);
const getString = (options: Options, key: string) => typeof options[key] === 'string' ? options[key] : undefined;
function required(options: Options, key: string) {
  const value = getString(options, key);
  if (!value?.trim()) throw new CliError(`Missing --${key}`);
  return value;
}

function flags(operation: Operation) {
  const keys = (operation.query ?? '').split(' ').filter(Boolean);
  if (operation.yes) keys.push('yes');
  if (operation.output === 'download') keys.push('out');
  if (operation.output === 'sse') keys.push('count');
  if (['upload', 'markdown', 'article'].includes(operation.input ?? '')) keys.push('file');
  if (['data', 'article'].includes(operation.input ?? '')) keys.push('data');
  if (operation.input === 'article') keys.push('title', 'summary', 'cover', 'category-id', 'tag-ids');
  if (operation.input === 'login') keys.push('username', 'password-stdin');
  if (operation.input === 'password') keys.push('password-stdin');
  if (operation.input === 'name' || (operation.input === 'upload' && operation.uploadLimit === 100)) keys.push('name');
  if (operation.input === 'order') keys.push('ids');
  return keys;
}

function usage(name: string, operation: Operation) {
  const positional = operation.path.match(/:(id|filename|token)/)?.[1];
  const options = flags(operation).map(key => `--${key}${['yes', 'password-stdin'].includes(key) ? '' : ' <value>'}`);
  return `blog ${name}${positional ? ` <${positional}>` : ''}${options.length ? `  ${options.join('  ')}` : ''}`;
}

function help(name?: string, operation?: Operation) {
  if (name && operation) console.log(usage(name, operation));
  else console.log('Usage: blog <command> [options]\n\n' + Object.entries(commands).map(([key, value]) => usage(key, value)).join('\n'));
  console.log('\nGlobal: --url <site-origin> (overrides BLOG_URL from the environment or .env), --json, --help.');
  console.log('Run config check to verify administrator access without logging in. See references/commands.md for setup.');
}

function jsonObject(text: string, label: string): Json {
  let result: unknown;
  try { result = JSON.parse(text); } catch { throw new CliError(`${label} must be valid JSON`); }
  if (!isObject(result)) throw new CliError(`${label} must be a JSON object`);
  return result;
}

function positiveInteger(input: string, label: string) {
  const number = Number(input);
  if (!/^[1-9]\d*$/.test(input) || !Number.isSafeInteger(number)) throw new CliError(`${label} must be a positive integer`);
  return number;
}

async function articlePayload(options: Options) {
  if (options.data !== undefined) {
    if (['title', 'summary', 'cover', 'category-id', 'tag-ids', 'file'].some(key => options[key] !== undefined)) {
      throw new CliError('Use --data alone or --file with article flags');
    }
    return jsonObject(await readFile(required(options, 'data'), 'utf8'), '--data');
  }
  return {
    title: required(options, 'title'),
    content: await readFile(required(options, 'file'), 'utf8'),
    summary: getString(options, 'summary'), cover: getString(options, 'cover'),
    categoryId: options['category-id'] === undefined ? undefined : positiveInteger(required(options, 'category-id'), 'Category ID'),
    tagIds: getString(options, 'tag-ids')?.split(',').map(id => positiveInteger(id, 'Tag ID')),
  };
}

async function loginPayload(config: Awaited<ReturnType<typeof readConfig>>, site: URL, options: Options) {
  const manual = options.username !== undefined;
  const username = manual ? required(options, 'username') : configuredUsername(config, site);
  const fromStdin = Boolean(options['password-stdin']);
  const password = manual || fromStdin
    ? (await passwords(fromStdin, ['Password']))[0]
    : configuredPassword(config);
  return { username, password };
}

async function payload(operation: Operation, options: Options): Promise<Json | FormData | undefined> {
  switch (operation.input) {
    case 'data': return jsonObject(await readFile(required(options, 'data'), 'utf8'), '--data');
    case 'markdown': return { markdown: await readFile(required(options, 'file'), 'utf8') };
    case 'article': return articlePayload(options);
    case 'name': return { name: required(options, 'name') };
    case 'order': {
      const ids = getString(options, 'ids');
      if (ids === undefined) throw new CliError('Provide the full playlist with --ids <id,id,...>');
      return { ids: ids ? ids.split(',').map(id => id.trim()) : [] };
    }
    case 'upload': {
      const path = required(options, 'file');
      const limit = operation.uploadLimit!;
      const file = await openAsBlob(path);
      if (!file.size || file.size > limit * 1024 * 1024) throw new CliError(`File must be nonempty and at most ${limit} MB`);
      const body = new FormData();
      body.set('file', file, basename(path));
      if (options.name !== undefined) body.set('name', required(options, 'name'));
      return body;
    }
    case 'password': {
      const [oldPassword, newPassword] = await passwords(Boolean(options['password-stdin']), ['Current password', 'New password']);
      return { oldPassword, newPassword };
    }
  }
}

function requestUrl(site: URL, operation: Operation, positionals: string[], options: Options) {
  const slot = operation.path.match(/:(id|filename|token)/)?.[1];
  if (positionals.length !== (slot ? 1 : 0)) throw new CliError(slot ? `Expected one <${slot}> argument` : 'Unexpected positional argument');
  const value = positionals[0];
  if (slot && (!value || !/^[A-Za-z0-9][A-Za-z0-9_.-]*$/.test(value))) throw new CliError(`Invalid ${slot}`);
  const path = slot ? operation.path.replace(`:${slot}`, encodeURIComponent(value)) : operation.path;
  const url = new URL(path, site);
  for (const key of operation.query?.split(' ') ?? []) {
    const value = getString(options, key);
    if (value === undefined) continue;
    if (key === 'pinned' && value !== 'true' && value !== 'false') throw new CliError('--pinned must be true or false');
    url.searchParams.set(key.replace(/-([a-z])/g, (_, letter: string) => letter.toUpperCase()), value);
  }
  if (operation.confirmationParam && options.yes) url.searchParams.set(operation.confirmationParam, 'true');
  return url;
}

function writeResult(result: unknown, json: boolean) {
  console.log(JSON.stringify(result, null, json ? 0 : 2));
}

function responseBody(response: Response) {
  if (!response.body) throw new CliError('Server returned no response body');
  return Readable.fromWeb(response.body as ReadableStream<Uint8Array>);
}

async function saveDownload(response: Response, path: string, json: boolean) {
  let handle;
  try { handle = await open(path, 'wx'); } catch (error) {
    await response.body?.cancel();
    throw error;
  }
  try {
    await pipeline(responseBody(response), handle.createWriteStream());
  } catch (error) {
    await handle.close();
    await rm(path, { force: true });
    throw error;
  }
  writeResult({ file: path, contentType: response.headers.get('content-type') }, json);
}

async function watch(response: Response, count: number) {
  if (!response.headers.get('content-type')?.startsWith('text/event-stream')) throw new CliError('Expected text/event-stream');
  const stream = responseBody(response);
  const lines = createInterface({ input: stream, crlfDelay: Infinity });
  let data: string[] = [];
  let received = 0;
  try {
    for await (const line of lines) {
      if (line.startsWith('data:')) data.push(line.slice(5).replace(/^ /, ''));
      if (line || !data.length) continue;
      writeResult(JSON.parse(data.join('\n')), true);
      data = [];
      if (++received >= count) return;
    }
    throw new CliError('Stats stream closed before completion');
  } finally {
    lines.close();
    stream.destroy();
  }
}

async function failure(response: Response) {
  let message = response.statusText || 'Request failed';
  if (response.headers.get('content-type')?.includes('json')) {
    const body: unknown = await response.json().catch(() => null);
    if (isObject(body) && typeof body.message === 'string') message = body.message;
  } else await response.body?.cancel();
  return new CliError(message, response.status);
}

const credentialHelp = 'Set BLOG_URL and a valid BLOG_TOKEN in .env beside SKILL.md. ' +
  'Or, to use a saved session, clear any BLOG_TOKEN overrides, set BLOG_URL, BLOG_USERNAME and BLOG_PASSWORD in .env, ' +
  'then run from the skill folder: node cli/blog.mjs auth login';

function credentialError(message: string, status?: number) {
  return new CliError(`${message} ${credentialHelp}`, status);
}

async function checkProfile(response: Response, site: URL, credential: Credential, json: boolean) {
  const profile: unknown = await response.json().catch(() => null);
  if (!isObject(profile) || !Number.isSafeInteger(profile.id) || typeof profile.username !== 'string' || !profile.username.trim()) {
    throw new CliError('Expected an administrator profile from the configured site');
  }
  writeResult({ authenticated: true, site: site.origin, source: credential.source }, json);
}

async function run(args: string[]) {
  const words = args.slice(0, 2).join(' ');
  const name = commands[words] ? words : commands[args[0]] ? args[0] : undefined;
  if (!name) {
    if (!args.length || (args.length === 1 && ['--help', '-h'].includes(args[0]))) return help();
    throw new CliError('Unknown command; run blog --help');
  }
  const operation = commands[name];
  const allowed = Object.fromEntries(flags(operation).map(key => [key, { type: ['yes', 'password-stdin'].includes(key) ? 'boolean' : 'string' } as const]));
  const { values: parsed, positionals } = parseArgs({ args: args.slice(name.split(' ').length), options: { ...common, ...allowed }, allowPositionals: true });
  const values: Options = parsed;
  if (values.help) return help(name, operation);
  if (operation.yes && !values.yes) throw new CliError('This action requires explicit confirmation with --yes');
  const config = await readConfig();
  const site = configuredSite(config, getString(values, 'url'));
  const url = requestUrl(site, operation, positionals, values);
  const auth = url.pathname.startsWith('/api/admin/');
  const login = operation.input === 'login';
  const check = name === 'config check';
  if (auth || login) requireSecureAuth(site);
  const credential = auth ? await credentialFor(site, () => configuredToken(config, site)).catch(error => {
    if (error instanceof CliError) throw credentialError(error.message);
    throw error;
  }) : undefined;
  if (auth && !credential) throw credentialError('No administrator credential for this site.');
  if (credential && !/^[\x21-\x7e]+$/.test(credential.token)) throw credentialError('Invalid BLOG_TOKEN or saved session token format.');
  const out = operation.output === 'download' ? required(values, 'out') : undefined;
  const limit = values.count === undefined ? Infinity : positiveInteger(required(values, 'count'), '--count');
  const payloadValue = login ? await loginPayload(config, site, values) : await payload(operation, values);
  const headers = new Headers({ Accept: { download: '*/*', rss: 'application/rss+xml', sse: 'text/event-stream', json: 'application/json' }[operation.output ?? 'json'] });
  if (credential) headers.set('blog-token', credential.token);
  if (payloadValue && !(payloadValue instanceof FormData)) headers.set('Content-Type', 'application/json');
  const body = payloadValue instanceof FormData ? payloadValue : payloadValue ? JSON.stringify(payloadValue) : undefined;
  const response = await fetch(url, {
    method: operation.method, headers, body, redirect: 'manual',
    signal: operation.output === 'sse' ? undefined : AbortSignal.timeout(operation.input === 'upload' || out ? 600_000 : 30_000),
  });
  if (!response.ok) {
    if (login) {
      await response.body?.cancel();
      throw new CliError('Login failed; check the site and credentials', response.status);
    }
    if (response.status === 401 && credential) {
      await response.body?.cancel();
      if (!check && credential.source === 'session') await clearSession(site);
      throw credentialError(`The server rejected the administrator credential (${credential.source}).`, response.status);
    }
    if (check) {
      await response.body?.cancel();
      if (response.status === 403) throw credentialError('The server denied administrator access.', response.status);
      throw new CliError('Unable to verify administrator access; check the site URL and server response', response.status);
    }
    throw await failure(response);
  }
  if (check && credential) return checkProfile(response, site, credential, Boolean(values.json));
  if (out) return saveDownload(response, out, Boolean(values.json));
  if (operation.output === 'sse') return watch(response, limit);
  if (operation.output === 'rss') {
    const xml = await response.text();
    return values.json ? writeResult({ xml }, true) : void process.stdout.write(xml + '\n');
  }
  let result: unknown = response.status === 204 ? null : await response.json();
  if (login) {
    if (!isObject(result) || typeof result.token !== 'string' || !result.token) throw new CliError('Login response contained no token');
    await saveToken(site, result.token);
    result = { authenticated: true, site: site.origin };
  }
  if (operation.signOut && credential?.source === 'session') await clearSession(site);
  if (operation.select === 'tracks') {
    const source = name === 'public playlist' && isObject(result) ? result.presentation : result;
    if (!isObject(source) || !Array.isArray(source.tracks)) throw new CliError('Invalid playlist response');
    result = source.tracks;
  }
  writeResult(result, Boolean(values.json));
}

run(process.argv.slice(2)).catch(error => {
  const message = error instanceof Error ? error.message : String(error);
  const status = error instanceof CliError ? error.status : undefined;
  const json = process.argv.slice(2).includes('--json');
  console.error(json ? JSON.stringify({ error: message, ...(status ? { status } : {}) }) : JSON.stringify(status ? `HTTP ${status}: ${message}` : message));
  process.exitCode = 1;
});
