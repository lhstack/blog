# Blog CLI

TypeScript CLI for the Blog REST API. Requires Node.js 22.18 or newer.

```sh
npm ci
npm test
npm run package:skill
```

Configure `BLOG_URL` and an administrator credential using the root/Skill environment guidance. Commands are listed in `../skills/references/commands.md` and operational workflows in `../skills/references/workflows.md`.

`backup create --yes --out FILE` downloads an explicitly confirmed SQLite backup ZIP containing a `blog.db` snapshot plus `attachments/` and `background-music/`. `backup restore --file FILE --yes` validates the archive and stages it for activation on the next application startup. The previous database and media files are retained under `.restore-staging/<restore-id>/previous`; make a separate copy of the data directory and test recovery on a disposable environment first. MySQL and PostgreSQL require native backup tools. Restore uploads are limited to 100 MB.
