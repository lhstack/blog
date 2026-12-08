import { createHash } from 'node:crypto';
import { mkdir, readFile, rename, rm, writeFile } from 'node:fs/promises';
import { homedir } from 'node:os';
import { join } from 'node:path';
import { randomUUID } from 'node:crypto';
import { createInterface } from 'node:readline/promises';
import { Writable } from 'node:stream';

export class CliError extends Error {
  constructor(message: string, readonly status?: number) { super(message); }
}

export function siteUrl(input: string): URL {
  let url: URL;
  try { url = new URL(input); } catch { throw new CliError('Specify a valid site origin with --url or BLOG_URL'); }
  if (!['http:', 'https:'].includes(url.protocol) || url.username || url.password || url.search || url.hash || url.pathname !== '/') {
    throw new CliError('Site URL must be an HTTP(S) origin without a path, query or credentials');
  }
  return url;
}

export function requireSecureAuth(site: URL) {
  const loopback = ['127.0.0.1', 'localhost', '[::1]'].includes(site.hostname);
  if (site.protocol !== 'https:' && !loopback) throw new CliError('Use HTTPS for remote login and authenticated commands');
}

function sessionPaths(site: URL) {
  const directory = process.env.BLOG_CONFIG_DIR || join(homedir(), '.config', 'blog-cli');
  const key = createHash('sha256').update(site.origin).digest('hex');
  return { directory, file: join(directory, `${key}.json`) };
}

export type Credential = { token: string; source: 'environment' | 'dotenv' | 'session' };

export async function credentialFor(site: URL, fileToken: () => string | undefined): Promise<Credential | undefined> {
  const injected = process.env.BLOG_TOKEN?.trim();
  if (injected) return { token: injected, source: 'environment' };
  const configured = fileToken();
  if (configured) return { token: configured, source: 'dotenv' };
  try {
    const session = JSON.parse(await readFile(sessionPaths(site).file, 'utf8'));
    if (!session || session.origin !== site.origin || typeof session.token !== 'string' || !session.token) {
      throw new CliError('Invalid stored session');
    }
    return { token: session.token, source: 'session' };
  } catch (error) {
    if ((error as NodeJS.ErrnoException).code === 'ENOENT') return undefined;
    if (error instanceof SyntaxError) throw new CliError('Invalid stored session');
    throw error;
  }
}

export async function saveToken(site: URL, token: string) {
  const { directory, file } = sessionPaths(site);
  const temporary = `${file}.${randomUUID()}.tmp`;
  await mkdir(directory, { recursive: true, mode: 0o700 });
  await writeFile(temporary, JSON.stringify({ origin: site.origin, token }), { mode: 0o600, flag: 'wx' });
  try { await rename(temporary, file); } finally { await rm(temporary, { force: true }); }
}

export async function clearSession(site: URL) {
  await rm(sessionPaths(site).file, { force: true });
}

export async function passwords(readStdin: boolean, labels: string[]) {
  if (readStdin) {
    const readline = createInterface({ input: process.stdin, crlfDelay: Infinity });
    const values: string[] = [];
    try {
      for await (const value of readline) {
        values.push(value);
        if (values.length === labels.length) break;
      }
    } finally { readline.close(); }
    if (values.length !== labels.length || values.some(value => !value)) {
      throw new CliError(`Expected ${labels.length} nonempty password line(s) on stdin`);
    }
    return values;
  }
  if (!process.stdin.isTTY) throw new CliError('Use --password-stdin when stdin is not a terminal');
  // Route terminal echo into a private sink; only the prompts go to stderr.
  const output = new Writable({ write(_chunk, _encoding, done) { done(); } });
  const readline = createInterface({ input: process.stdin, output, terminal: true, historySize: 0 });
  const values: string[] = [];
  try {
    for (const label of labels) {
      process.stderr.write(`${label}: `);
      const value = await readline.question('');
      process.stderr.write('\n');
      if (!value) throw new CliError('Password is required');
      values.push(value);
    }
  } finally { readline.close(); }
  return values;
}
