import { readFile } from 'node:fs/promises';
import { parseEnv } from 'node:util';
import { CliError, siteUrl } from './session.js';

// Resolve from the CLI entry point, never from the current working directory.
const envFile = new URL('../.env', import.meta.url);
const setupHint = 'Copy .env.example to .env beside SKILL.md and fill in the settings';

export async function readConfig() {
  let text: string;
  try {
    text = await readFile(envFile, 'utf8');
  } catch (error) {
    if ((error as NodeJS.ErrnoException).code === 'ENOENT') return {};
    throw new CliError('Cannot read .env; check its file permissions');
  }
  try {
    const { BLOG_URL, BLOG_USERNAME, BLOG_PASSWORD, BLOG_TOKEN } = parseEnv(text);
    return { BLOG_URL, BLOG_USERNAME, BLOG_PASSWORD, BLOG_TOKEN };
  } catch {
    throw new CliError('Cannot parse .env; check its KEY=value syntax');
  }
}

type Config = Awaited<ReturnType<typeof readConfig>>;

export function configuredSite(config: Config, override?: string) {
  const input = override ?? process.env.BLOG_URL ?? config.BLOG_URL;
  if (!input?.trim()) throw new CliError(`Missing site URL. ${setupHint} (BLOG_URL), or pass --url <site-origin>`);
  return siteUrl(input);
}

export function configuredToken(config: Config, site: URL) {
  const token = config.BLOG_TOKEN?.trim();
  if (!token || !config.BLOG_URL?.trim()) return undefined;
  return siteUrl(config.BLOG_URL).origin === site.origin ? token : undefined;
}

export function configuredUsername(config: Config, site: URL) {
  if (!config.BLOG_URL?.trim() || siteUrl(config.BLOG_URL).origin !== site.origin) {
    throw new CliError('Set BLOG_URL in .env to the login site, or use auth login --username for a manual login');
  }
  if (!config.BLOG_USERNAME?.trim()) throw new CliError(`Missing BLOG_USERNAME. ${setupHint}, or pass --username`);
  return config.BLOG_USERNAME;
}

export function configuredPassword(config: Config) {
  if (!config.BLOG_PASSWORD?.trim()) throw new CliError(`Missing BLOG_PASSWORD. ${setupHint}, or use --password-stdin`);
  return config.BLOG_PASSWORD;
}
