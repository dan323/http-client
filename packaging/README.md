# Packaging

Package-manager files for the command line (`httpc`) and the MCP server (`httpc-mcp`), made from the release archives (they need Java 21).
They are kept here so they change together with a release; the published copies are in a Homebrew tap and, if wanted, a Scoop bucket.

| File | Where it goes |
|------|---------------|
| `homebrew/httpc.rb`, `homebrew/httpc-mcp.rb` | `Formula/` of a repository named `homebrew-http-client` (`brew install dan323/http-client/httpc`) |
| `scoop/httpc.json`, `scoop/httpc-mcp.json` | `bucket/` of a Scoop bucket, or installed straight from the raw file |

Scoop without a bucket: `scoop install https://raw.githubusercontent.com/dan323/http-client/master/packaging/scoop/httpc.json` (no automatic updates).

## The Homebrew tap updates itself

The last job of [release.yml](../.github/workflows/release.yml) (`homebrew-tap`) runs after a final release (a tag without a suffix such as `-rc1`). It runs `packaging/update-tap.sh`, which copies `homebrew/*.rb` into the tap with the `url` and `sha256` of the new archives, and pushes the commit to the tap. The files here are the templates: they only need a change when the formula itself changes.

One-time setup (the repository owner): create a fine-grained personal access token limited to the repository `dan323/homebrew-http-client` with *Contents: Read and write*, and save it as the repository secret `HOMEBREW_TAP_TOKEN` (Settings > Secrets and variables > Actions). Without the secret the job only prints a warning. If the job fails after the release was published, fix the cause and run the workflow again for the tag. Running it again for an old tag leaves the tap as it is if the tag has no `update-tap.sh` or the tap already has a newer version.

Run by hand: `packaging/update-tap.sh VERSION ARCHIVE_DIR TAP_DIR`.

## At each release (by hand)

1. Take the new `sha256` of each archive from the release page (or `gh release view vX.Y.Z --json assets`).
2. Homebrew (when not using the job above): change `url` and `sha256` in both formulas. Scoop: change `version`, `url`, `hash` and `extract_dir` (in a bucket, `checkver` and `autoupdate` do this).
3. Check: `brew style` and `brew audit --strict` on the formulas in a tap, Scoop's `bin/checkver.ps1` (for example `.\bin\checkver.ps1 -App httpc -Dir <bucket folder>`) and `scoop-validate` on the manifests.
4. Copy the Scoop manifests to the bucket. Copy the formulas to the tap only when not using the job above (otherwise the older ones here would overwrite the new ones).

Last checked by hand: on Linux (the `homebrew/brew` container), `brew install` of both formulas from the published tap (1.0.0), `httpc --list`, and `httpc-mcp` answering `initialize` and `tools/list`; `brew test`, `brew style` and `brew audit --strict` on the formulas as they are here (the tap gets the `httpc-mcp` test at the next release). On Windows, `scoop install` of `httpc-mcp.json` 1.0.0 from the raw file, then in Claude Code the server connected, listed and analyzed a sample and sent a `POST` after asking for confirmation; `scoop install` of `httpc.json` 1.0.0 from the file, then `httpc --help`, and `--list` and `--check` on a sample (nothing sent). Not run: Homebrew on macOS.

## IntelliJ plugin updates

`update-plugins-xml.sh VERSION PLUGIN_ZIP REPOSITORY OUT_FILE` writes `updatePlugins.xml`, which the release workflow attaches to every release. The IDE reads it from `https://github.com/dan323/http-client/releases/latest/download/updatePlugins.xml` (GitHub redirects to the latest final release), so a release candidate is never offered. No account or secret is needed.
