#!/usr/bin/env node

// dist/index.js
import { openAsBlob } from "node:fs";
import { open, readFile as readFile3, rm as rm2 } from "node:fs/promises";
import { basename } from "node:path";
import { createInterface as createInterface2 } from "node:readline";
import { Readable } from "node:stream";
import { pipeline } from "node:stream/promises";
import { parseArgs } from "node:util";

// dist/commands.js
var publicPath = "/api/public";
var admin = "/api/admin";
var presentation = `${admin}/settings/site/presentation`;
var profile = `${admin}/profile`;
var articles = `${admin}/articles`;
var music = `${presentation}/music`;
var formats = Object.freeze({ json: "json", download: "download", sse: "sse", rss: "rss" });
var get = (path, query, output) => ({ method: "GET", path, query, output });
var post = (path, input, extra) => ({ method: "POST", path, input, ...extra });
var put = (path, input = "data") => ({ method: "PUT", path, input });
var remove = (path) => ({ method: "DELETE", path, yes: true });
var download = (path) => get(path, void 0, formats.download);
var upload = (path, uploadLimit) => post(path, "upload", { uploadLimit });
var articleQuery = "keyword category-id tag-id sort page size";
var commands = Object.assign(/* @__PURE__ */ Object.create(null), {
  "public site": get(`${publicPath}/site`),
  "public home": get(`${publicPath}/home`),
  "public about": get(`${publicPath}/about`),
  "public articles": get(`${publicPath}/articles`, articleQuery),
  "public article": get(`${publicPath}/articles/:id`),
  "public preview": get(`${publicPath}/preview/:token`),
  "public archives": get(`${publicPath}/archives`),
  "public categories": get(`${publicPath}/categories`),
  "public tags": get(`${publicPath}/tags`),
  "public comments": get(`${publicPath}/articles/:id/comments`),
  "public comment": post(`${publicPath}/articles/:id/comments`, "data", { yes: true }),
  "public status-options": get(`${publicPath}/status-options`),
  "public rss": get("/rss.xml", void 0, formats.rss),
  "public stats": get(`${publicPath}/site/stats`),
  "public dashboard": get(`${publicPath}/site/dashboard`),
  "public watch": get(`${publicPath}/site/stats/stream`, void 0, formats.sse),
  "public typewriter": get(`${publicPath}/typewriter`),
  "public playlist": { ...get(`${publicPath}/site`), select: "tracks" },
  "public music": download(`${publicPath}/music/:id`),
  "public attachment": download("/media/:filename"),
  "public site-avatar": download("/media/site-avatar/:filename"),
  "public profile-avatar": download("/media/profile-avatar/:filename"),
  "config check": get(profile),
  "auth login": post("/api/auth/login", "login"),
  "auth status": get(profile),
  "auth logout": post(`${profile}/logout`, void 0, { signOut: true }),
  "profile get": get(profile),
  "profile set": put(profile),
  "profile avatar-upload": upload(`${profile}/avatar`, 5),
  "profile password": { ...put(`${profile}/password`, "password"), yes: true, signOut: true },
  "dashboard": get(`${admin}/dashboard`),
  "diagnostics": get(`${admin}/diagnostics`),
  "backup create": { method: "POST", path: `${admin}/backups`, output: "download", yes: true, confirmationParam: "confirm" },
  "backup restore": { ...upload(`${admin}/backups/restore`, 100), yes: true, confirmationParam: "confirm" },
  "article list": get(articles, `${articleQuery} status from to`),
  "article get": get(`${articles}/:id`),
  "article preview": get(`${articles}/:id`),
  "article create": post(articles, "article"),
  "article update": { ...put(`${articles}/:id`, "article"), yes: true },
  "article publish": post(`${articles}/:id/publish`, void 0, { query: "pinned", yes: true }),
  "article withdraw": post(`${articles}/:id/withdraw`, void 0, { yes: true }),
  "article pin": post(`${articles}/:id/pin?pinned=true`, void 0, { yes: true }),
  "article unpin": post(`${articles}/:id/pin?pinned=false`, void 0, { yes: true }),
  "article delete": remove(`${articles}/:id`),
  "article versions": get(`${articles}/:id/versions`),
  "article schedule": put(`${articles}/:id/operations`, "data"),
  "article operations": get(`${articles}/:id/operations`),
  "article preview-link": post(`${articles}/:id/preview-link`, void 0, { yes: true }),
  "category list": get(`${admin}/categories`),
  "category create": post(`${admin}/categories`, "data"),
  "category update": put(`${admin}/categories/:id`),
  "category delete": remove(`${admin}/categories/:id`),
  "tag list": get(`${admin}/tags`),
  "tag create": post(`${admin}/tags`, "data"),
  "tag update": put(`${admin}/tags/:id`),
  "tag delete": remove(`${admin}/tags/:id`),
  "comment list": get(`${admin}/comments`, "status page size article-id from to"),
  "comment approve": post(`${admin}/comments/:id/moderate?action=approve`, void 0, { yes: true }),
  "comment reject": post(`${admin}/comments/:id/moderate?action=reject`, void 0, { yes: true }),
  "comment delete": remove(`${admin}/comments/:id`),
  "comment rules-get": get(`${admin}/comments/keyword-rules`),
  "comment rules-status": get(`${admin}/comments/keyword-rules/enabled`),
  "comment rules-set": put(`${admin}/comments/keyword-rules`),
  "comment rules-enable": post(`${admin}/comments/keyword-rules/enable`, void 0, { yes: true }),
  "comment rules-disable": post(`${admin}/comments/keyword-rules/disable`, void 0, { yes: true }),
  "attachment list": get(`${admin}/attachments`, "page kind keyword from to"),
  "attachment upload": upload(`${admin}/attachments`, 20),
  "attachment download": download(`${admin}/attachments/files/:filename`),
  "attachment rename": put(`${admin}/attachments/:id`, "name"),
  "attachment delete": remove(`${admin}/attachments/:id`),
  "site identity-get": get(`${admin}/settings/site/identity`),
  "site identity-set": put(`${admin}/settings/site/identity`),
  "site settings-get": get(`${admin}/settings/site`),
  "site settings-set": put(`${admin}/settings/site`),
  "site avatar-get": get(`${admin}/settings/site/avatar`),
  "site avatar-set": put(`${admin}/settings/site/avatar`),
  "site avatar-upload": upload(`${admin}/settings/site/avatar`, 5),
  "site about-get": get(`${presentation}/about`),
  "site about-set": put(`${presentation}/about`, "markdown"),
  "site typewriter-get": get(`${admin}/settings/typewriter`),
  "site typewriter-set": put(`${admin}/settings/typewriter`),
  "music list": { ...get(presentation), select: "tracks" },
  "music upload": { ...upload(music, 100), yes: true },
  "music rename": put(`${music}/:id/name`, "name"),
  "music order": put(`${music}/order`, "order"),
  "music remove": remove(`${music}/:id`)
});

// dist/config.js
import { readFile as readFile2 } from "node:fs/promises";
import { parseEnv } from "node:util";

// dist/session.js
import { createHash } from "node:crypto";
import { mkdir, readFile, rename, rm, writeFile } from "node:fs/promises";
import { homedir } from "node:os";
import { join } from "node:path";
import { randomUUID } from "node:crypto";
import { createInterface } from "node:readline/promises";
import { Writable } from "node:stream";
var CliError = class extends Error {
  status;
  constructor(message, status) {
    super(message);
    this.status = status;
  }
};
function siteUrl(input) {
  let url;
  try {
    url = new URL(input);
  } catch {
    throw new CliError("Specify a valid site origin with --url or BLOG_URL");
  }
  if (!["http:", "https:"].includes(url.protocol) || url.username || url.password || url.search || url.hash || url.pathname !== "/") {
    throw new CliError("Site URL must be an HTTP(S) origin without a path, query or credentials");
  }
  return url;
}
function requireSecureAuth(site) {
  const loopback = ["127.0.0.1", "localhost", "[::1]"].includes(site.hostname);
  if (site.protocol !== "https:" && !loopback)
    throw new CliError("Use HTTPS for remote login and authenticated commands");
}
function sessionPaths(site) {
  const directory = process.env.BLOG_CONFIG_DIR || join(homedir(), ".config", "blog-cli");
  const key = createHash("sha256").update(site.origin).digest("hex");
  return { directory, file: join(directory, `${key}.json`) };
}
async function credentialFor(site, fileToken) {
  const injected = process.env.BLOG_TOKEN?.trim();
  if (injected)
    return { token: injected, source: "environment" };
  const configured = fileToken();
  if (configured)
    return { token: configured, source: "dotenv" };
  try {
    const session = JSON.parse(await readFile(sessionPaths(site).file, "utf8"));
    if (!session || session.origin !== site.origin || typeof session.token !== "string" || !session.token) {
      throw new CliError("Invalid stored session");
    }
    return { token: session.token, source: "session" };
  } catch (error) {
    if (error.code === "ENOENT")
      return void 0;
    if (error instanceof SyntaxError)
      throw new CliError("Invalid stored session");
    throw error;
  }
}
async function saveToken(site, token) {
  const { directory, file } = sessionPaths(site);
  const temporary = `${file}.${randomUUID()}.tmp`;
  await mkdir(directory, { recursive: true, mode: 448 });
  await writeFile(temporary, JSON.stringify({ origin: site.origin, token }), { mode: 384, flag: "wx" });
  try {
    await rename(temporary, file);
  } finally {
    await rm(temporary, { force: true });
  }
}
async function clearSession(site) {
  await rm(sessionPaths(site).file, { force: true });
}
async function passwords(readStdin, labels) {
  if (readStdin) {
    const readline2 = createInterface({ input: process.stdin, crlfDelay: Infinity });
    const values2 = [];
    try {
      for await (const value of readline2) {
        values2.push(value);
        if (values2.length === labels.length)
          break;
      }
    } finally {
      readline2.close();
    }
    if (values2.length !== labels.length || values2.some((value) => !value)) {
      throw new CliError(`Expected ${labels.length} nonempty password line(s) on stdin`);
    }
    return values2;
  }
  if (!process.stdin.isTTY)
    throw new CliError("Use --password-stdin when stdin is not a terminal");
  const output = new Writable({ write(_chunk, _encoding, done) {
    done();
  } });
  const readline = createInterface({ input: process.stdin, output, terminal: true, historySize: 0 });
  const values = [];
  try {
    for (const label of labels) {
      process.stderr.write(`${label}: `);
      const value = await readline.question("");
      process.stderr.write("\n");
      if (!value)
        throw new CliError("Password is required");
      values.push(value);
    }
  } finally {
    readline.close();
  }
  return values;
}

// dist/config.js
var envFile = new URL("../.env", import.meta.url);
var setupHint = "Copy .env.example to .env beside SKILL.md and fill in the settings";
async function readConfig() {
  let text;
  try {
    text = await readFile2(envFile, "utf8");
  } catch (error) {
    if (error.code === "ENOENT")
      return {};
    throw new CliError("Cannot read .env; check its file permissions");
  }
  try {
    const { BLOG_URL, BLOG_USERNAME, BLOG_PASSWORD, BLOG_TOKEN } = parseEnv(text);
    return { BLOG_URL, BLOG_USERNAME, BLOG_PASSWORD, BLOG_TOKEN };
  } catch {
    throw new CliError("Cannot parse .env; check its KEY=value syntax");
  }
}
function configuredSite(config, override) {
  const input = override ?? process.env.BLOG_URL ?? config.BLOG_URL;
  if (!input?.trim())
    throw new CliError(`Missing site URL. ${setupHint} (BLOG_URL), or pass --url <site-origin>`);
  return siteUrl(input);
}
function configuredToken(config, site) {
  const token = config.BLOG_TOKEN?.trim();
  if (!token || !config.BLOG_URL?.trim())
    return void 0;
  return siteUrl(config.BLOG_URL).origin === site.origin ? token : void 0;
}
function configuredUsername(config, site) {
  if (!config.BLOG_URL?.trim() || siteUrl(config.BLOG_URL).origin !== site.origin) {
    throw new CliError("Set BLOG_URL in .env to the login site, or use auth login --username for a manual login");
  }
  if (!config.BLOG_USERNAME?.trim())
    throw new CliError(`Missing BLOG_USERNAME. ${setupHint}, or pass --username`);
  return config.BLOG_USERNAME;
}
function configuredPassword(config) {
  if (!config.BLOG_PASSWORD?.trim())
    throw new CliError(`Missing BLOG_PASSWORD. ${setupHint}, or use --password-stdin`);
  return config.BLOG_PASSWORD;
}

// dist/index.js
var common = { url: { type: "string" }, json: { type: "boolean" }, help: { type: "boolean", short: "h" } };
var isObject = (value) => value !== null && typeof value === "object" && !Array.isArray(value);
var getString = (options, key) => typeof options[key] === "string" ? options[key] : void 0;
function required(options, key) {
  const value = getString(options, key);
  if (!value?.trim())
    throw new CliError(`Missing --${key}`);
  return value;
}
function flags(operation) {
  const keys = (operation.query ?? "").split(" ").filter(Boolean);
  if (operation.yes)
    keys.push("yes");
  if (operation.output === "download")
    keys.push("out");
  if (operation.output === "sse")
    keys.push("count");
  if (["upload", "markdown", "article"].includes(operation.input ?? ""))
    keys.push("file");
  if (["data", "article"].includes(operation.input ?? ""))
    keys.push("data");
  if (operation.input === "article")
    keys.push("title", "summary", "cover", "category-id", "tag-ids");
  if (operation.input === "login")
    keys.push("username", "password-stdin");
  if (operation.input === "password")
    keys.push("password-stdin");
  if (operation.input === "name" || operation.input === "upload" && operation.uploadLimit === 100)
    keys.push("name");
  if (operation.input === "order")
    keys.push("ids");
  return keys;
}
function usage(name, operation) {
  const positional = operation.path.match(/:(id|filename|token)/)?.[1];
  const options = flags(operation).map((key) => `--${key}${["yes", "password-stdin"].includes(key) ? "" : " <value>"}`);
  return `blog ${name}${positional ? ` <${positional}>` : ""}${options.length ? `  ${options.join("  ")}` : ""}`;
}
function help(name, operation) {
  if (name && operation)
    console.log(usage(name, operation));
  else
    console.log("Usage: blog <command> [options]\n\n" + Object.entries(commands).map(([key, value]) => usage(key, value)).join("\n"));
  console.log("\nGlobal: --url <site-origin> (overrides BLOG_URL from the environment or .env), --json, --help.");
  console.log("Run config check to verify administrator access without logging in. See references/commands.md for setup.");
}
function jsonObject(text, label) {
  let result;
  try {
    result = JSON.parse(text);
  } catch {
    throw new CliError(`${label} must be valid JSON`);
  }
  if (!isObject(result))
    throw new CliError(`${label} must be a JSON object`);
  return result;
}
function positiveInteger(input, label) {
  const number = Number(input);
  if (!/^[1-9]\d*$/.test(input) || !Number.isSafeInteger(number))
    throw new CliError(`${label} must be a positive integer`);
  return number;
}
async function articlePayload(options) {
  if (options.data !== void 0) {
    if (["title", "summary", "cover", "category-id", "tag-ids", "file"].some((key) => options[key] !== void 0)) {
      throw new CliError("Use --data alone or --file with article flags");
    }
    return jsonObject(await readFile3(required(options, "data"), "utf8"), "--data");
  }
  return {
    title: required(options, "title"),
    content: await readFile3(required(options, "file"), "utf8"),
    summary: getString(options, "summary"),
    cover: getString(options, "cover"),
    categoryId: options["category-id"] === void 0 ? void 0 : positiveInteger(required(options, "category-id"), "Category ID"),
    tagIds: getString(options, "tag-ids")?.split(",").map((id) => positiveInteger(id, "Tag ID"))
  };
}
async function loginPayload(config, site, options) {
  const manual = options.username !== void 0;
  const username = manual ? required(options, "username") : configuredUsername(config, site);
  const fromStdin = Boolean(options["password-stdin"]);
  const password = manual || fromStdin ? (await passwords(fromStdin, ["Password"]))[0] : configuredPassword(config);
  return { username, password };
}
async function payload(operation, options) {
  switch (operation.input) {
    case "data":
      return jsonObject(await readFile3(required(options, "data"), "utf8"), "--data");
    case "markdown":
      return { markdown: await readFile3(required(options, "file"), "utf8") };
    case "article":
      return articlePayload(options);
    case "name":
      return { name: required(options, "name") };
    case "order": {
      const ids = getString(options, "ids");
      if (ids === void 0)
        throw new CliError("Provide the full playlist with --ids <id,id,...>");
      return { ids: ids ? ids.split(",").map((id) => id.trim()) : [] };
    }
    case "upload": {
      const path = required(options, "file");
      const limit = operation.uploadLimit;
      const file = await openAsBlob(path);
      if (!file.size || file.size > limit * 1024 * 1024)
        throw new CliError(`File must be nonempty and at most ${limit} MB`);
      const body = new FormData();
      body.set("file", file, basename(path));
      if (options.name !== void 0)
        body.set("name", required(options, "name"));
      return body;
    }
    case "password": {
      const [oldPassword, newPassword] = await passwords(Boolean(options["password-stdin"]), ["Current password", "New password"]);
      return { oldPassword, newPassword };
    }
  }
}
function requestUrl(site, operation, positionals, options) {
  const slot = operation.path.match(/:(id|filename|token)/)?.[1];
  if (positionals.length !== (slot ? 1 : 0))
    throw new CliError(slot ? `Expected one <${slot}> argument` : "Unexpected positional argument");
  const value = positionals[0];
  if (slot && (!value || !/^[A-Za-z0-9][A-Za-z0-9_.-]*$/.test(value)))
    throw new CliError(`Invalid ${slot}`);
  const path = slot ? operation.path.replace(`:${slot}`, encodeURIComponent(value)) : operation.path;
  const url = new URL(path, site);
  for (const key of operation.query?.split(" ") ?? []) {
    const value2 = getString(options, key);
    if (value2 === void 0)
      continue;
    if (key === "pinned" && value2 !== "true" && value2 !== "false")
      throw new CliError("--pinned must be true or false");
    url.searchParams.set(key.replace(/-([a-z])/g, (_, letter) => letter.toUpperCase()), value2);
  }
  if (operation.confirmationParam && options.yes)
    url.searchParams.set(operation.confirmationParam, "true");
  return url;
}
function writeResult(result, json) {
  console.log(JSON.stringify(result, null, json ? 0 : 2));
}
function responseBody(response) {
  if (!response.body)
    throw new CliError("Server returned no response body");
  return Readable.fromWeb(response.body);
}
async function saveDownload(response, path, json) {
  let handle;
  try {
    handle = await open(path, "wx");
  } catch (error) {
    await response.body?.cancel();
    throw error;
  }
  try {
    await pipeline(responseBody(response), handle.createWriteStream());
  } catch (error) {
    await handle.close();
    await rm2(path, { force: true });
    throw error;
  }
  writeResult({ file: path, contentType: response.headers.get("content-type") }, json);
}
async function watch(response, count) {
  if (!response.headers.get("content-type")?.startsWith("text/event-stream"))
    throw new CliError("Expected text/event-stream");
  const stream = responseBody(response);
  const lines = createInterface2({ input: stream, crlfDelay: Infinity });
  let data = [];
  let received = 0;
  try {
    for await (const line of lines) {
      if (line.startsWith("data:"))
        data.push(line.slice(5).replace(/^ /, ""));
      if (line || !data.length)
        continue;
      writeResult(JSON.parse(data.join("\n")), true);
      data = [];
      if (++received >= count)
        return;
    }
    throw new CliError("Stats stream closed before completion");
  } finally {
    lines.close();
    stream.destroy();
  }
}
async function failure(response) {
  let message = response.statusText || "Request failed";
  if (response.headers.get("content-type")?.includes("json")) {
    const body = await response.json().catch(() => null);
    if (isObject(body) && typeof body.message === "string")
      message = body.message;
  } else
    await response.body?.cancel();
  return new CliError(message, response.status);
}
var credentialHelp = "Set BLOG_URL and a valid BLOG_TOKEN in .env beside SKILL.md. Or, to use a saved session, clear any BLOG_TOKEN overrides, set BLOG_URL, BLOG_USERNAME and BLOG_PASSWORD in .env, then run from the skill folder: node cli/blog.mjs auth login";
function credentialError(message, status) {
  return new CliError(`${message} ${credentialHelp}`, status);
}
async function checkProfile(response, site, credential, json) {
  const profile2 = await response.json().catch(() => null);
  if (!isObject(profile2) || !Number.isSafeInteger(profile2.id) || typeof profile2.username !== "string" || !profile2.username.trim()) {
    throw new CliError("Expected an administrator profile from the configured site");
  }
  writeResult({ authenticated: true, site: site.origin, source: credential.source }, json);
}
async function run(args) {
  const words = args.slice(0, 2).join(" ");
  const name = commands[words] ? words : commands[args[0]] ? args[0] : void 0;
  if (!name) {
    if (!args.length || args.length === 1 && ["--help", "-h"].includes(args[0]))
      return help();
    throw new CliError("Unknown command; run blog --help");
  }
  const operation = commands[name];
  const allowed = Object.fromEntries(flags(operation).map((key) => [key, { type: ["yes", "password-stdin"].includes(key) ? "boolean" : "string" }]));
  const { values: parsed, positionals } = parseArgs({ args: args.slice(name.split(" ").length), options: { ...common, ...allowed }, allowPositionals: true });
  const values = parsed;
  if (values.help)
    return help(name, operation);
  if (operation.yes && !values.yes)
    throw new CliError("This action requires explicit confirmation with --yes");
  const config = await readConfig();
  const site = configuredSite(config, getString(values, "url"));
  const url = requestUrl(site, operation, positionals, values);
  const auth = url.pathname.startsWith("/api/admin/");
  const login = operation.input === "login";
  const check = name === "config check";
  if (auth || login)
    requireSecureAuth(site);
  const credential = auth ? await credentialFor(site, () => configuredToken(config, site)).catch((error) => {
    if (error instanceof CliError)
      throw credentialError(error.message);
    throw error;
  }) : void 0;
  if (auth && !credential)
    throw credentialError("No administrator credential for this site.");
  if (credential && !/^[\x21-\x7e]+$/.test(credential.token))
    throw credentialError("Invalid BLOG_TOKEN or saved session token format.");
  const out = operation.output === "download" ? required(values, "out") : void 0;
  const limit = values.count === void 0 ? Infinity : positiveInteger(required(values, "count"), "--count");
  const payloadValue = login ? await loginPayload(config, site, values) : await payload(operation, values);
  const headers = new Headers({ Accept: { download: "*/*", rss: "application/rss+xml", sse: "text/event-stream", json: "application/json" }[operation.output ?? "json"] });
  if (credential)
    headers.set("blog-token", credential.token);
  if (payloadValue && !(payloadValue instanceof FormData))
    headers.set("Content-Type", "application/json");
  const body = payloadValue instanceof FormData ? payloadValue : payloadValue ? JSON.stringify(payloadValue) : void 0;
  const response = await fetch(url, {
    method: operation.method,
    headers,
    body,
    redirect: "manual",
    signal: operation.output === "sse" ? void 0 : AbortSignal.timeout(operation.input === "upload" || out ? 6e5 : 3e4)
  });
  if (!response.ok) {
    if (login) {
      await response.body?.cancel();
      throw new CliError("Login failed; check the site and credentials", response.status);
    }
    if (response.status === 401 && credential) {
      await response.body?.cancel();
      if (!check && credential.source === "session")
        await clearSession(site);
      throw credentialError(`The server rejected the administrator credential (${credential.source}).`, response.status);
    }
    if (check) {
      await response.body?.cancel();
      if (response.status === 403)
        throw credentialError("The server denied administrator access.", response.status);
      throw new CliError("Unable to verify administrator access; check the site URL and server response", response.status);
    }
    throw await failure(response);
  }
  if (check && credential)
    return checkProfile(response, site, credential, Boolean(values.json));
  if (out)
    return saveDownload(response, out, Boolean(values.json));
  if (operation.output === "sse")
    return watch(response, limit);
  if (operation.output === "rss") {
    const xml = await response.text();
    return values.json ? writeResult({ xml }, true) : void process.stdout.write(xml + "\n");
  }
  let result = response.status === 204 ? null : await response.json();
  if (login) {
    if (!isObject(result) || typeof result.token !== "string" || !result.token)
      throw new CliError("Login response contained no token");
    await saveToken(site, result.token);
    result = { authenticated: true, site: site.origin };
  }
  if (operation.signOut && credential?.source === "session")
    await clearSession(site);
  if (operation.select === "tracks") {
    const source = name === "public playlist" && isObject(result) ? result.presentation : result;
    if (!isObject(source) || !Array.isArray(source.tracks))
      throw new CliError("Invalid playlist response");
    result = source.tracks;
  }
  writeResult(result, Boolean(values.json));
}
run(process.argv.slice(2)).catch((error) => {
  const message = error instanceof Error ? error.message : String(error);
  const status = error instanceof CliError ? error.status : void 0;
  const json = process.argv.slice(2).includes("--json");
  console.error(json ? JSON.stringify({ error: message, ...status ? { status } : {} }) : JSON.stringify(status ? `HTTP ${status}: ${message}` : message));
  process.exitCode = 1;
});
