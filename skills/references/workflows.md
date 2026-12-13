# Blog CLI workflows

Examples use `blog` as shorthand for `node cli/blog.mjs` from the skill folder. Use the same site origin for every command. See [Commands and payloads](commands.md) for setup and all available flags.

## Publish or edit a Markdown article

1. Find IDs with `blog category list --json` and `blog tag list --json`. If the user has approved a local cover or attachment, run `blog attachment upload --file <path> --json` and use the returned `url` as the cover or in the Markdown.
2. Create a draft with `blog article create --title <title> --file <markdown> --json`. Supply `--summary`, `--cover`, `--category-id`, and `--tag-ids` as needed. Report the returned draft ID.
3. Run `blog article preview <id> --json`. This does not add a public view. Show the target site, ID, title, and the important content or metadata changes.
4. For browser review, request `blog article preview-link <id> --yes --json`; share the returned tokenized URL only with intended reviewers. It grants access to the draft for seven days, so treat it as a secret.
5. Once the user approves publication on that site, run `blog article publish <id> --yes --json`. Verify through the published article list, rather than adding an unnecessary public detail view.

For updates, read existing fields first and preserve fields not being changed. The update is a full replacement and takes effect immediately for a published article. Obtain explicit approval before updating, withdrawing, pinning, unpinning, or deleting an article. Confirm the resource and its ID before deleting categories, tags, or attachments.

## Moderate and maintain the site

- Run `blog diagnostics --json` before maintenance. For SQLite, `blog backup create --yes --out <path>` downloads the database snapshot with attachments/music. Store the ZIP securely. To restore, first preserve the current data directory, then run `blog backup restore --file <path> --yes`; this validates the archive and stages a restore for the next application startup. The previous database and media are retained under `.restore-staging/<restore-id>/previous`. Test recovery using a disposable copy first. MySQL/PostgreSQL use native backup tooling.
- Before moderating, show the comment and action. For keyword rules, inspect `blog comment rules-get --json`, update the full keyword list with `blog comment rules-set --data <json-file>`, and explicitly pause/resume matching with `blog comment rules-disable/enable --yes`. Matched comments remain pending review and include the matched reason.
- Read the current site or profile settings and preserve unchanged fields. Show proposed values before applying them. `site about-set --file <markdown>` reads Markdown; `site typewriter-set --data <json>` replaces the entire schedule. Let the user run `blog profile password --yes` in their own terminal. For file-based avatar uploads use JAR; Native supports avatar URLs.
- Use `blog music list --json` for track IDs. Upload only the approved file with `blog music upload --file <path> --yes`; it is public immediately. MP3, PCM WAV, and native FLAC are supported up to 100 MB each. `blog music order --ids <id,id,...>` takes the full playlist in the intended order. `blog music remove <id> --yes` requires explicit approval.

## Update the site's public contact links

1. Run `blog site identity-get --json` to read the current settings. If `github` and `email` are absent from the response, the server may not support contact settings yet; do not send an update for those fields.
2. Prepare `site-identity.json` with the current `name`, `title`, and `description`. Add only the contact fields the user wants to change. Example (replace the identity text with the current values):

   ```json
   {
     "name": "Example Blog",
     "title": "Notes on software",
     "description": "A personal blog about building software.",
     "github": "https://github.com/example/project",
     "email": "hello@example.com"
   }
   ```

3. Show the target site and proposed values, and get explicit approval before applying them. These values are public; never use the administrator's email without explicit approval to publish it. To hide an existing contact link, use an empty string for that field.
4. Run `blog site identity-set --data site-identity.json --json`. Verify the result with `blog public site --json`, checking the changed fields without modifying anything else.

## Browse as a visitor

- Use `blog public articles` with `--keyword`, `--category-id`, `--tag-id`, `--sort`, `--page`, or `--size`. `public home`, `public about`, `public archives`, `public categories`, `public tags`, and `public typewriter` expose the corresponding public data.
- `blog public article <id>` increments the view counter. Use authenticated `article preview` for editorial checks. Use `blog public watch --count 1` for a bounded SSE check, or `blog public rss --json` for RSS wrapped in JSON.
- Get public track IDs with `blog public playlist --json`. Downloads require `--out`; choose a user-approved path. The CLI refuses to overwrite existing files.
- Comment submission is a write. Show the target site, article ID, and exact comment. After approval, run `blog public comment <id> --data <payload.json> --yes`. A successful submission may still be awaiting moderation.
