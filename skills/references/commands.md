# Blog CLI

CLI calls the existing REST API and never connects to the database. Requires Node.js 22.18+.

```sh
# From the skill folder (the one containing SKILL.md), using the configured site.
node cli/blog.mjs public site --json  # Identify the site without credentials.
node cli/blog.mjs config check --json  # Verify administrator access if needed; no login.
node cli/blog.mjs article create --title 'Example' --file ./post.md --json
node cli/blog.mjs article preview 42  # Replace 42 with the draft ID.
node cli/blog.mjs article publish 42 --yes
node cli/blog.mjs public articles --keyword Example --page 1 --size 10 --json
```

In this reference, `blog` is shorthand for `node cli/blog.mjs` from the skill folder. Use an absolute path to `blog.mjs` when working from elsewhere. The CLI still reads `.env` next to `SKILL.md`. Copy `.env.example` to `.env` and set `BLOG_URL` to an HTTP(S) origin without a path, query, or credentials. `--url` (after the command) overrides the `BLOG_URL` environment variable, which overrides `.env`. There is no default site. Remote authenticated requests require HTTPS.

Administrator commands prefer a nonempty process `BLOG_TOKEN`, then `BLOG_TOKEN` from `.env` if the selected origin matches that file's `BLOG_URL`, then a saved session for the selected origin. Do not override the site origin when using an injected token. A rejected credential does not trigger login or a retry with another credential.

`blog config check --json` verifies the selected credential with a read-only request to the administrator profile endpoint. It returns `{ "authenticated": true, "site": "https://blog.example.com", "source": "dotenv" }` on success (`source` can also be `environment` or `session`). It does not print profile data, write session files, or log in. On missing or rejected credentials, it exits nonzero and explains how to configure `.env` or create a session. On success, no `auth` command is needed.

If you choose to create a saved session, run `auth login` yourself. It reads `BLOG_USERNAME` and `BLOG_PASSWORD` from `.env` only for the origin specified in that file. These fields do not trigger automatic login. To enter credentials manually, use `auth login --username <name>`; the CLI prompts without echoing and does not use the file password. Use `--password-stdin` to supply the password from standard input instead, with either `--username` or the matching configured username. Never pass passwords as command arguments. Login writes an origin-specific token file (mode `0600` on Unix) under `~/.config/blog-cli/`, overridable with `BLOG_CONFIG_DIR`. It does not write a password to the session file. `profile password --password-stdin --yes` reads the current and new passwords on separate lines. The server can share tokens across logins; logout or password change can also invalidate the browser session.

Commands default to pretty JSON, or one compact JSON object/value with `--json`. SSE is newline-delimited JSON (`public watch --count 1` for one snapshot); RSS is XML unless `--json` is set. Failures go to stderr with a nonzero exit code. Downloads require `--out`, stream to disk, and refuse to overwrite existing files. Uploads use file-backed multipart parts. Fetch redirects are not followed, so authenticated requests must target the canonical origin. Use `blog --help` or `blog <command> --help` for flags.

## API coverage

| API area | CLI commands |
| --- | --- |
| Public site, home, about, categories, tags, archives, typewriter | `public site/home/about/categories/tags/archives/typewriter` |
| Public articles, search/filter/sort/pagination, article status options | `public articles`, `public article <id>`, `public status-options` |
| Public approved comments and submission | `public comments <article-id>`, `public comment <article-id> --data COMMENT.json --yes` |
| Public RSS, snapshot/dashboard and SSE | `public rss/stats/dashboard/watch` |
| Public playlist and media | `public playlist`, `public music <id> --out FILE`, `public attachment/site-avatar/profile-avatar <filename> --out FILE` |
| Administrator access check, login, logout, profile and password | `config check`, `auth login/status/logout`, `profile get/set/avatar-upload/password` |
| Admin dashboard and diagnostics | `dashboard`, `diagnostics`, `backup create/restore` (SQLite only; restore needs `--yes`) |
| Admin articles, version history, operations, and expiring preview shares | `article list/get/preview/versions/schedule/operations/preview-link/publish/withdraw/pin/unpin/delete` |
| Category and tag management | `category list/create/update/delete`, `tag list/create/update/delete` |
| Comment queue, keyword moderation rules, and moderation | `comment list/rules-get/rules-status/rules-set/rules-enable/rules-disable/approve/reject/delete` |
| Attachment management | `attachment list/upload/download/rename/delete` |
| Site identity, public contact links, filing information and site avatar | `site identity-get/identity-set/settings-get/settings-set/avatar-get/avatar-set/avatar-upload` |
| About page and typewriter schedule | `site about-get/about-set/typewriter-get/typewriter-set` |
| Background music | `music list/upload/rename/order/remove` |

- Keyword moderation rules can be edited with `comment rules-set --data FILE` and globally enabled/disabled with `comment rules-enable/disable --yes`; matched comments enter pending review and expose the matching reason.

`backup create --yes --out FILE` creates a SQLite ZIP snapshot. `backup restore --file FILE --yes` validates and stages a SQLite backup; it is applied only on the next application startup, after a restore plan is explicitly confirmed. The prior database/media files remain under `.restore-staging/<restore-id>/previous` for rollback. Archive validation checks paths, size, SQLite integrity, and required core tables. MySQL/PostgreSQL use their native backup tools. The restore upload is limited to 100 MB.

## Files and payloads

`--data FILE` expects a UTF-8 JSON object; fields match the REST request. Example payloads:

| Command | Required and optional fields |
| --- | --- |
| `article create/update` | `title`, `content` (Markdown), `summary`, `cover`, `categoryId`, `tagIds` |
| `category create/update` | `name`, `slug`, `description`, `sortOrder` |
| `tag create/update` | `name`, `color` |
| `public comment` | `author`, `content`, optional `email`, `website` |
| `profile set` | `nickname`, optional `avatar`, `email` |
| `site identity-set` | `name`, `title`, `description`, optional `github`, `email` |
| `site settings-set` | `icpNumber`, `policeNumber`, `policeUrl` |
| `site avatar-set` | `url` (empty string resets the setting) |
| `site typewriter-set` | `entries`: array of `{ "text": "…", "daysMask": 127, "startMinute": 0, "endMinute": 0 }` (Mon=1, Sun=64; equal times mean all day) |

For `site identity-set --data FILE`, keep the current `name`, `title`, and `description` in the JSON unless changing them. Missing or blank identity text resets that field to its default. On servers that support site contact settings, `github` accepts an HTTPS GitHub profile, organization, or repository URL (not the GitHub homepage), and `email` accepts a public contact email address, not the administrator's account email. Omit a contact field to keep its current value; send `""` to clear it and hide its public link. These settings are stored on the server, not in the Skill's `.env`.

Article commands accept either `--data` or Markdown `--file` with `--title` and optional `--summary`, `--cover`, `--category-id`, `--tag-ids` (comma-separated). New articles are always drafts. `article update` is a **full replacement** and can change live content; read existing fields and preserve those you are not changing. `site about-set --file ABOUT.md` reads Markdown; an empty file clears the about page.

Use `attachment upload --file FILE` to get its `url` for Markdown or cover, `attachment download <filename>` with the last segment of that URL, and `attachment rename/delete <id>` with its ID. `music upload --file FILE --yes` publishes a track immediately (optional `--name`); use `music order --ids ID1,ID2,...` for the full playlist. Background music accepts MP3, PCM WAV and native FLAC, up to 100 MB each; ordinary attachments remain limited to 20 MB and avatars to 5 MB.

See [Workflows](workflows.md) for publishing, maintenance, and visitor tasks.
