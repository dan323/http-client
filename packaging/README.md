# Packaging

Package-manager files for the command line (`httpc`) and the MCP server (`httpc-mcp`), made from the release archives (they need Java 21).
They are kept here so they change together with a release; the published copies are in a Homebrew tap and, if wanted, a Scoop bucket.

| File | Where it goes |
|------|---------------|
| `homebrew/httpc.rb`, `homebrew/httpc-mcp.rb` | `Formula/` of a repository named `homebrew-http-client` (`brew install dan323/http-client/httpc`) |
| `scoop/httpc.json`, `scoop/httpc-mcp.json` | `bucket/` of a Scoop bucket, or installed straight from the raw file |

Scoop without a bucket: `scoop install https://raw.githubusercontent.com/dan323/http-client/master/packaging/scoop/httpc.json` (no automatic updates).

## At each release

1. Take the new `sha256` of each archive from the release page (or `gh release view vX.Y.Z --json assets`).
2. Homebrew: change `url` and `sha256` in both formulas. Scoop: change `version`, `url`, `hash` and `extract_dir` (in a bucket, `checkver` and `autoupdate` do this).
3. Check: `brew style` and `brew audit --strict` on the formulas in a tap, Scoop's `bin/checkver.ps1` (for example `.\bin\checkver.ps1 -App httpc -Dir <bucket folder>`) and `scoop-validate` on the manifests.
4. Copy the files to the tap (and bucket).

Last checked by hand: `brew style` on both formulas; on Windows, `scoop install` of `httpc-mcp.json` 1.0.0 from the raw file, then in Claude Code the server connected, listed and analyzed a sample and sent a `POST` after asking for confirmation. Not run: a real `brew install`, and the `httpc` Scoop manifest.
